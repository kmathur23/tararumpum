from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import date
import json
import math
import os
import time
from typing import Any

from travel_app.services.gemma_planner import generate_day_plan_with_gemma
from travel_app.services.open_data import geocode_place, query_city_pois, query_pois_along_route, route_between
from travel_app.services.rag import build_rag_context_text, retrieve_india_context

PACE_MAP = {
    "Relaxed": "relaxed",
    "Balanced": "balanced",
    "Cover all tourist spots": "cover_all",
}

CITY_STATION_HINTS = {
    "ahmedabad": "Ahmedabad Junction (ADI)",
    "amritsar": "Amritsar Junction (ASR)",
    "bengaluru": "KSR Bengaluru City Junction (SBC)",
    "bhopal": "Bhopal Junction (BPL)",
    "chandigarh": "Chandigarh Junction (CDG)",
    "chennai": "Chennai Central (MAS)",
    "coimbatore": "Coimbatore Junction (CBE)",
    "dehradun": "Dehradun Railway Station (DDN)",
    "delhi": "New Delhi Railway Station (NDLS)",
    "goa": "Madgaon Junction (MAO)",
    "hyderabad": "Secunderabad Junction (SC)",
    "indore": "Indore Junction (INDB)",
    "jaipur": "Jaipur Junction (JP)",
    "kanpur": "Kanpur Central (CNB)",
    "kochi": "Ernakulam Junction (ERS)",
    "kolkata": "Howrah Junction (HWH)",
    "lucknow": "Lucknow Charbagh (LKO)",
    "mumbai": "Mumbai CSMT (CSMT)",
    "mysuru": "Mysuru Junction (MYS)",
    "nagpur": "Nagpur Junction (NGP)",
    "pune": "Pune Junction (PUNE)",
    "surat": "Surat Railway Station (ST)",
    "varanasi": "Varanasi Junction (BSB)",
    "visakhapatnam": "Visakhapatnam Junction (VSKP)",
}

CITY_AIRPORT_HINTS = {
    "ahmedabad": "Sardar Vallabhbhai Patel International Airport (AMD)",
    "amritsar": "Sri Guru Ram Dass Jee International Airport (ATQ)",
    "bengaluru": "Kempegowda International Airport (BLR)",
    "bhopal": "Raja Bhoj Airport (BHO)",
    "chandigarh": "Chandigarh International Airport (IXC)",
    "chennai": "Chennai International Airport (MAA)",
    "coimbatore": "Coimbatore International Airport (CJB)",
    "dehradun": "Jolly Grant Airport (DED)",
    "delhi": "Indira Gandhi International Airport (DEL)",
    "goa": "Manohar International Airport (GOX)",
    "hyderabad": "Rajiv Gandhi International Airport (HYD)",
    "indore": "Devi Ahilya Bai Holkar Airport (IDR)",
    "jaipur": "Jaipur International Airport (JAI)",
    "kanpur": "Kanpur Airport (KNU)",
    "kochi": "Cochin International Airport (COK)",
    "kolkata": "Netaji Subhas Chandra Bose International Airport (CCU)",
    "lucknow": "Chaudhary Charan Singh International Airport (LKO)",
    "mumbai": "Chhatrapati Shivaji Maharaj International Airport (BOM)",
    "mysuru": "Mysore Airport (MYQ)",
    "nagpur": "Dr. Babasaheb Ambedkar International Airport (NAG)",
    "pune": "Pune Airport (PNQ)",
    "surat": "Surat Airport (STV)",
    "varanasi": "Lal Bahadur Shastri International Airport (VNS)",
    "visakhapatnam": "Visakhapatnam International Airport (VTZ)",
}
ITINERARY_CACHE_TTL_SEC = 900
_ITINERARY_CACHE: dict[str, tuple[float, dict[str, Any]]] = {}
FAST_LOCAL_LLM_MODEL = os.getenv("FAST_LOCAL_LLM_MODEL", "llama3.2:1b")
QUALITY_LOCAL_LLM_MODEL = os.getenv("QUALITY_LOCAL_LLM_MODEL", "gemma3:12b")


def _canonical_model_name(value: str | None) -> str:
    text = str(value or "").strip().lower()
    alias_map = {
        "llama3-1b": "llama3.2:1b",
        "llama3:1b": "llama3.2:1b",
        "llama3.1:1b": "llama3.2:1b",
        "llama3.1-1b": "llama3.2:1b",
        "llama3.2:1b": "llama3.2:1b",
        "llama 3 1b": "llama3.2:1b",
        "llama 3.1 1b": "llama3.2:1b",
        "1b": "llama3.2:1b",
        "fast": "llama3.2:1b",
        "gemma1b": "gemma3:1b",
        "gemma3-1b": "gemma3:1b",
        "gemma3:1b": "gemma3:1b",
        "gemma3-12b": "gemma3:12b",
        "gemma3:12b": "gemma3:12b",
        "12b": "gemma3:12b",
        "quality": "gemma3:12b",
        "llama3.1:8b": "llama3.1:8b",
        "llama3.1-8b": "llama3.1:8b",
        "llama3:8b": "llama3.1:8b",
    }
    return alias_map.get(text, str(value or "").strip())


def _dedupe_models(values: list[str]) -> list[str]:
    out: list[str] = []
    seen = set()
    for value in values:
        clean = _canonical_model_name(value).strip()
        if not clean:
            continue
        key = clean.lower()
        if key in seen:
            continue
        seen.add(key)
        out.append(clean)
    return out


def _suggest_transport(distance_km: float, pace: str) -> str:
    if distance_km < 250:
        return "Car or train (comfortable and flexible)"
    if distance_km < 700:
        return "Train for comfort, or car if you want flexible en-route stops"
    if pace == "cover_all":
        return "Flight + local cab to maximize sightseeing time"
    return "Train or flight + local transport"


def _daily_stop_count(pace: str) -> int:
    if pace == "relaxed":
        return 2
    if pace == "cover_all":
        return 4
    return 3


def _pace_notes(pace: str) -> list[str]:
    if pace == "relaxed":
        return ["Keep buffer time for rest and long meals.", "Prefer early return to hotel."]
    if pace == "cover_all":
        return ["Start early each day to avoid crowd and traffic.", "Use pre-booked tickets where possible."]
    return ["Mix major attractions with light evening activities."]


def _is_meaningful_name(name: str | None) -> bool:
    if not name:
        return False
    normalized = name.strip().lower()
    if not normalized:
        return False
    return normalized not in {"unnamed place", "unnamed", "unknown", "none", "-"}


def _split_day_poi_names(pois: list[dict[str, Any]], per_day: int, days: int, destination: str) -> list[list[str]]:
    names: list[str] = []
    seen = set()
    for row in pois:
        name = row.get("name")
        if not _is_meaningful_name(name):
            continue
        clean = str(name).strip()
        low = clean.lower()
        if low in seen:
            continue
        seen.add(low)
        names.append(clean)

    if not names:
        names = [
            f"{destination} heritage walk",
            f"{destination} local market exploration",
            f"{destination} sunset viewpoint",
            f"{destination} cultural food street",
        ]

    chunks: list[list[str]] = []
    cursor = 0
    for _ in range(days):
        day_items: list[str] = []
        for _ in range(per_day):
            day_items.append(names[cursor % len(names)])
            cursor += 1
        chunks.append(day_items)
    return chunks


def _safe_fetch(label: str, fn, *args, **kwargs) -> tuple[list[dict[str, Any]], str | None]:
    try:
        return fn(*args, **kwargs), None
    except Exception:
        return [], f"{label} temporarily unavailable due to provider timeout."


def _parallel_fetch(specs: list[tuple[str, Any, tuple[Any, ...], dict[str, Any]]]) -> tuple[dict[str, list[dict[str, Any]]], list[str]]:
    if not specs:
        return {}, []

    results: dict[str, list[dict[str, Any]]] = {}
    warnings: list[str] = []
    max_workers = min(8, len(specs))

    with ThreadPoolExecutor(max_workers=max_workers) as executor:
        future_map = {
            executor.submit(_safe_fetch, label, fn, *args, **kwargs): label
            for label, fn, args, kwargs in specs
        }

        for future in as_completed(future_map):
            label = future_map[future]
            try:
                rows, warning = future.result()
                results[label] = rows
                if warning:
                    warnings.append(warning)
            except Exception:
                results[label] = []
                warnings.append(f"{label} temporarily unavailable due to provider timeout.")

    return results, warnings


def _payload_signature(payload: dict[str, Any]) -> str:
    stable_payload = {
        "source": payload.get("source"),
        "destination": payload.get("destination"),
        "start_date": payload.get("start_date"),
        "days": payload.get("days"),
        "pace": payload.get("pace"),
        "travel_mode": payload.get("travel_mode"),
        "budget_tier": payload.get("budget_tier"),
        "interests": payload.get("interests", []),
        "dietary_preferences": payload.get("dietary_preferences", []),
        "with_kids": payload.get("with_kids", False),
        "senior_citizens": payload.get("senior_citizens", False),
        "quick_mode": payload.get("quick_mode", True),
        "enable_local_llm": payload.get("enable_local_llm", False),
        "local_llm_model": payload.get("local_llm_model", "auto"),
        "enable_rag_enrichment": payload.get("enable_rag_enrichment", True),
        "enable_quality_refine": payload.get("enable_quality_refine", False),
        "use_onnx_runtime": payload.get("use_onnx_runtime", False),
        "via_cities": payload.get("via_cities", []),
        "via_city_stays": payload.get("via_city_stays", []),
        "optimize_waypoints": payload.get("optimize_waypoints", True),
        "avoid_night_driving": payload.get("avoid_night_driving", True),
    }
    return json.dumps(stable_payload, sort_keys=True, default=str)


def _itinerary_cache_get(signature: str) -> dict[str, Any] | None:
    row = _ITINERARY_CACHE.get(signature)
    if not row:
        return None
    ts, value = row
    if (time.time() - ts) > ITINERARY_CACHE_TTL_SEC:
        _ITINERARY_CACHE.pop(signature, None)
        return None
    return json.loads(json.dumps(value))


def _itinerary_cache_set(signature: str, value: dict[str, Any]) -> None:
    _ITINERARY_CACHE[signature] = (time.time(), json.loads(json.dumps(value)))


def _llm_model_candidates(preference: str | None) -> list[str]:
    pref = str(preference or "").strip().lower()
    if not pref or pref == "auto":
        return _dedupe_models([FAST_LOCAL_LLM_MODEL, "gemma3:1b", "llama3.1:8b", "gemma3:12b"])
    if pref in {"1b", "fast", "llama3-1b", "llama3.2:1b", "llama3:1b", "llama3.1:1b", "gemma3:1b"}:
        return _dedupe_models([_canonical_model_name(pref), FAST_LOCAL_LLM_MODEL, "gemma3:1b"])
    if pref in {"12b", "quality", "gemma3:12b"}:
        return _dedupe_models([QUALITY_LOCAL_LLM_MODEL, FAST_LOCAL_LLM_MODEL, "gemma3:1b"])
    return _dedupe_models([_canonical_model_name(preference), FAST_LOCAL_LLM_MODEL, "gemma3:1b"])


def _llm_timeout_for_model(model_name: str, quick_mode: bool) -> int:
    lower_name = str(model_name).lower()
    if "1b" in lower_name:
        return 22 if quick_mode else 38
    if "8b" in lower_name or "9b" in lower_name:
        return 45 if quick_mode else 70
    if "12b" in lower_name or "13b" in lower_name:
        return 65 if quick_mode else 95
    return 35 if quick_mode else 55


def _quality_refine_model(preference: str | None) -> str:
    pref = str(preference or "").strip().lower()
    normalized = _canonical_model_name(pref)
    if normalized.endswith(":1b"):
        return "llama3.1:8b"
    if normalized.endswith(":8b"):
        return normalized
    if normalized.endswith(":12b"):
        return normalized
    return QUALITY_LOCAL_LLM_MODEL


def _haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    earth_radius_km = 6371.0
    phi1 = math.radians(lat1)
    phi2 = math.radians(lat2)
    dphi = math.radians(lat2 - lat1)
    dlambda = math.radians(lon2 - lon1)
    a = math.sin(dphi / 2) ** 2 + math.cos(phi1) * math.cos(phi2) * math.sin(dlambda / 2) ** 2
    return 2 * earth_radius_km * math.atan2(math.sqrt(a), math.sqrt(1 - a))


def _endpoint_buffer_km(total_distance_km: float) -> float:
    if total_distance_km < 180:
        return 10.0
    if total_distance_km < 450:
        return 18.0
    return 28.0


def _filter_enroute_points(
    points: list[dict[str, Any]],
    source_geo: dict[str, Any],
    destination_geo: dict[str, Any],
    distance_km: float,
) -> list[dict[str, Any]]:
    if not points:
        return points

    src_lat, src_lon = float(source_geo["lat"]), float(source_geo["lon"])
    dst_lat, dst_lon = float(destination_geo["lat"]), float(destination_geo["lon"])
    min_buffer = _endpoint_buffer_km(distance_km)

    out = []
    for point in points:
        lat = point.get("lat")
        lon = point.get("lon")
        if not isinstance(lat, (int, float)) or not isinstance(lon, (int, float)):
            continue

        dist_from_source = _haversine_km(float(lat), float(lon), src_lat, src_lon)
        dist_from_destination = _haversine_km(float(lat), float(lon), dst_lat, dst_lon)
        if dist_from_source < min_buffer or dist_from_destination < min_buffer:
            continue
        out.append(point)

    return out if out else points


def _suggest_dishes_from_cuisine(cuisine_value: str | None) -> list[str]:
    if not cuisine_value:
        return ["Local specialty thali", "House special curry", "Seasonal local dish"]

    cuisine_map = {
        "south_indian": ["Masala dosa", "Idli-vada", "Bisi bele bath"],
        "north_indian": ["Paneer tikka", "Dal makhani", "Butter naan combo"],
        "indian": ["Veg/Non-veg thali", "Biryani", "Tandoori platter"],
        "biryani": ["Hyderabadi biryani", "Egg biryani", "Raita combo"],
        "street_food": ["Pani puri", "Pav bhaji", "Dahi papdi chaat"],
        "chinese": ["Hakka noodles", "Chilli paneer", "Veg manchurian"],
        "italian": ["Wood-fired pizza", "Arrabbiata pasta", "Garlic bread"],
        "vegetarian": ["Paneer butter masala", "Dal tadka", "Veg pulao"],
        "seafood": ["Fish fry", "Prawn curry", "Crab masala"],
        "breakfast": ["Poha", "Upma", "Stuffed paratha"],
    }

    tokens = [token.strip().lower().replace(" ", "_") for token in str(cuisine_value).replace(";", ",").split(",") if token.strip()]
    dishes: list[str] = []
    for token in tokens:
        for key, options in cuisine_map.items():
            if key in token:
                dishes.extend(options)

    if not dishes:
        dishes = ["Chef special", "Popular local dish", "Regional specialty"]

    # Preserve order, remove duplicates, keep concise.
    seen = set()
    unique = []
    for dish in dishes:
        key = dish.lower()
        if key in seen:
            continue
        seen.add(key)
        unique.append(dish)
        if len(unique) >= 3:
            break
    return unique


def _enrich_food_points(points: list[dict[str, Any]]) -> list[dict[str, Any]]:
    enriched = []
    for point in points:
        tags = dict(point.get("tags", {}) or {})
        tags["recommended_dishes"] = _suggest_dishes_from_cuisine(str(tags.get("cuisine", "")))
        enriched.append({**point, "tags": tags})
    return enriched


def _pace_profile(pace: str) -> dict[str, float]:
    if pace == "relaxed":
        return {"drive_hours_per_day": 5.5, "via_sightseeing_days": 1.0, "destination_days": 2.5}
    if pace == "cover_all":
        return {"drive_hours_per_day": 6.0, "via_sightseeing_days": 1.1, "destination_days": 3.0}
    return {"drive_hours_per_day": 7.0, "via_sightseeing_days": 0.75, "destination_days": 2.0}


def _recommend_trip_days(duration_hr: float, via_count: int, pace: str, requested_via_days_total: int = 0) -> int:
    profile = _pace_profile(pace)
    drive_days = max(1, math.ceil(duration_hr / profile["drive_hours_per_day"]))
    via_component = max(via_count * profile["via_sightseeing_days"], float(max(0, requested_via_days_total)))
    sightseeing_days = profile["destination_days"] + via_component
    return max(2, math.ceil(drive_days + sightseeing_days))


def _day_fit(selected_days: int, recommended_days: int) -> dict[str, Any]:
    if selected_days < recommended_days:
        return {
            "status": "insufficient",
            "message": f"Selected {selected_days} days may be tight. Recommended: {recommended_days} days.",
        }
    if selected_days > recommended_days + 1:
        return {
            "status": "fewer_days_possible",
            "message": f"This route can likely be completed in around {recommended_days} days.",
        }
    return {
        "status": "well_matched",
        "message": f"Selected duration is aligned with the suggested {recommended_days}-day plan.",
    }


def _poi_name_list(pois: list[dict[str, Any]], limit: int = 4) -> list[str]:
    names: list[str] = []
    seen = set()
    for row in pois:
        name = row.get("name")
        if not _is_meaningful_name(name):
            continue
        clean = str(name).strip()
        key = clean.lower()
        if key in seen:
            continue
        seen.add(key)
        names.append(clean)
        if len(names) >= limit:
            break
    return names


def _build_multicity_day_plan(
    source: str,
    destination: str,
    pace: str,
    planned_days: int,
    via_city_recommendations: list[dict[str, Any]],
    destination_pois: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    day_plan: list[dict[str, Any]] = []
    day_number = 1
    previous_city = source

    for city_plan in via_city_recommendations:
        city_name = city_plan.get("city", "Via city")
        highlights = _poi_name_list(city_plan.get("tourist_spots", []), limit=2)
        hotels = _poi_name_list(city_plan.get("hotels", []), limit=1)
        stay_days = int(city_plan.get("recommended_stay_nights", 0))
        days_at_city = max(1, stay_days if stay_days > 0 else 1)

        afternoon = [highlights[0]] if highlights else [f"{city_name} main market and landmark visit"]
        evening = []
        if city_plan.get("recommended_night_halt"):
            if hotels:
                evening.append(f"Check in near {hotels[0]}")
            else:
                evening.append(f"Check in at a central hotel in {city_name}")
        else:
            evening.append(f"Short halt in {city_name} before continuing onward")
        if len(highlights) > 1:
            evening.append(highlights[1])

        day_plan.append(
            {
                "day": day_number,
                "base_city": city_name,
                "morning": [f"Drive from {previous_city} to {city_name}"],
                "afternoon": afternoon,
                "evening": evening if evening else [f"{city_name} local food trail"],
                "notes": [city_plan.get("reason", "Plan city stop with buffer"), *_pace_notes(pace)],
            }
        )
        previous_city = city_name
        day_number += 1

        for extra_day in range(2, days_at_city + 1):
            highlight = highlights[(extra_day - 1) % len(highlights)] if highlights else f"{city_name} curated highlights"
            day_plan.append(
                {
                    "day": day_number,
                    "base_city": city_name,
                    "morning": [f"{city_name} local heritage and neighborhood walk"],
                    "afternoon": [highlight],
                    "evening": [f"{city_name} market and food trail"],
                    "notes": [f"Additional stay day ({extra_day}/{days_at_city}) in {city_name}.", *_pace_notes(pace)],
                }
            )
            day_number += 1

    consumed_days = len(day_plan)
    destination_days = max(1, planned_days - consumed_days)
    destination_chunks = _split_day_poi_names(
        destination_pois,
        per_day=_daily_stop_count(pace),
        days=destination_days,
        destination=destination,
    )

    for index in range(destination_days):
        items = destination_chunks[index]
        morning = items[: max(1, len(items) // 2)]
        remainder = items[max(1, len(items) // 2) :]
        afternoon = remainder[:1] if remainder else [f"{destination} local culture trail"]
        evening = remainder[1:] if len(remainder) > 1 else ["Dinner and rest near city center"]

        notes = _pace_notes(pace)
        if index == 0:
            notes = [f"Arrive from {previous_city} and settle in {destination}.", *notes]

        day_plan.append(
            {
                "day": day_number,
                "base_city": destination,
                "morning": morning,
                "afternoon": afternoon,
                "evening": evening,
                "notes": notes,
            }
        )
        day_number += 1

    return day_plan


def _parse_via_cities(raw_value: Any) -> list[str]:
    if isinstance(raw_value, list):
        values = [str(item).strip() for item in raw_value if str(item).strip()]
        return values[:4]

    if isinstance(raw_value, str):
        values = [token.strip() for token in raw_value.split(",") if token.strip()]
        return values[:4]

    return []


def _city_stay_key(value: str) -> str:
    compact = " ".join(str(value).strip().split()).lower()
    if "," in compact:
        compact = compact.split(",")[0].strip()
    return compact


def _parse_via_city_stays(raw_value: Any) -> dict[str, int]:
    out: dict[str, int] = {}
    if isinstance(raw_value, dict):
        iterable = [{"city": key, "days": value} for key, value in raw_value.items()]
    elif isinstance(raw_value, list):
        iterable = raw_value
    else:
        return out

    for row in iterable:
        if not isinstance(row, dict):
            continue
        city = str(row.get("city", "")).strip()
        if not city:
            continue
        try:
            days = int(row.get("days", 1))
        except Exception:
            days = 1
        out[_city_stay_key(city)] = max(0, min(14, days))
    return out


def _short_name(value: str | None) -> str:
    if not value:
        return ""
    return str(value).split(",")[0].strip()


def _city_station_hint(city_name: str) -> str:
    short = _short_name(city_name) or city_name
    key = _city_stay_key(short)
    return CITY_STATION_HINTS.get(key, f"{short} Junction")


def _city_airport_hint(city_name: str) -> str:
    short = _short_name(city_name) or city_name
    key = _city_stay_key(short)
    return CITY_AIRPORT_HINTS.get(key, f"{short} Airport")


def _duration_text(hours_value: float) -> str:
    hours = max(0.2, float(hours_value))
    whole = int(hours)
    mins = int(round((hours - whole) * 60))
    if mins == 60:
        whole += 1
        mins = 0
    return f"{whole}h {mins:02d}m"


def _estimate_leg_metrics(
    route_points: list[dict[str, Any]],
    total_distance_km: float,
    total_duration_hr: float,
) -> list[dict[str, Any]]:
    if len(route_points) < 2:
        return []

    air_distances: list[float] = []
    for idx in range(len(route_points) - 1):
        start = route_points[idx]
        end = route_points[idx + 1]
        leg_air_km = _haversine_km(float(start["lat"]), float(start["lon"]), float(end["lat"]), float(end["lon"]))
        air_distances.append(max(12.0, leg_air_km))

    total_air_km = sum(air_distances)
    if total_air_km <= 0:
        total_air_km = float(len(air_distances))

    legs: list[dict[str, Any]] = []
    for idx, air_km in enumerate(air_distances):
        ratio = air_km / total_air_km
        legs.append(
            {
                "from_city": route_points[idx]["name"],
                "to_city": route_points[idx + 1]["name"],
                "distance_km": round(max(20.0, total_distance_km * ratio), 1),
                "road_duration_hr": round(max(0.7, total_duration_hr * ratio), 1),
            }
        )
    return legs


def _segment_optimal_mode(distance_km: float, pace: str) -> str:
    if distance_km < 170:
        return "Road"
    if distance_km < 500:
        return "Train"
    if pace == "cover_all":
        return "Flight"
    if distance_km < 800:
        return "Train"
    return "Flight"


def _build_segment_options(from_city: str, to_city: str, distance_km: float, road_duration_hr: float, pace: str) -> dict[str, Any]:
    road_option = {
        "mode": "Road (Car/SUV)",
        "duration_hr": round(road_duration_hr, 1),
        "duration_text": _duration_text(road_duration_hr),
        "pickup_point": f"Start from {_short_name(from_city)} city center",
        "drop_point": f"Arrive at {_short_name(to_city)} city center",
        "notes": "Best for flexible sightseeing stops and service detours.",
    }

    options = [road_option]
    if distance_km >= 120:
        train_duration = max(1.5, round(road_duration_hr * (0.82 if distance_km >= 300 else 0.9) + 0.4, 1))
        options.append(
            {
                "mode": "Train",
                "duration_hr": train_duration,
                "duration_text": _duration_text(train_duration),
                "pickup_point": _city_station_hint(from_city),
                "drop_point": _city_station_hint(to_city),
                "notes": "Comfortable for intercity travel; book confirmed seats in advance.",
            }
        )

    if distance_km >= 360:
        flight_duration = max(2.1, round((distance_km / 620.0) + 1.7, 1))
        options.append(
            {
                "mode": "Flight",
                "duration_hr": flight_duration,
                "duration_text": _duration_text(flight_duration),
                "pickup_point": _city_airport_hint(from_city),
                "drop_point": _city_airport_hint(to_city),
                "notes": "Fastest option for long segments; account for airport check-in and transfer time.",
            }
        )

    optimal_mode = _segment_optimal_mode(distance_km, pace)
    for row in options:
        row["is_optimal"] = row["mode"].lower().startswith(optimal_mode.lower())

    return {
        "from_city": _short_name(from_city),
        "to_city": _short_name(to_city),
        "distance_km": round(distance_km, 1),
        "road_duration_hr": round(road_duration_hr, 1),
        "road_duration_text": _duration_text(road_duration_hr),
        "optimal_mode": optimal_mode,
        "options": options,
    }


def _build_travel_options(route_points: list[dict[str, Any]], distance_km: float, duration_hr: float, pace: str) -> dict[str, Any]:
    segments: list[dict[str, Any]] = []
    for leg in _estimate_leg_metrics(route_points, distance_km, duration_hr):
        segments.append(
            _build_segment_options(
                from_city=str(leg["from_city"]),
                to_city=str(leg["to_city"]),
                distance_km=float(leg["distance_km"]),
                road_duration_hr=float(leg["road_duration_hr"]),
                pace=pace,
            )
        )

    return {
        "overall_recommendation": _suggest_transport(distance_km, pace),
        "segments": segments,
    }


def _hour_label(hour_value: float) -> str:
    normalized = hour_value % 24
    hour = int(normalized)
    minute = int(round((normalized - hour) * 60))
    if minute == 60:
        minute = 0
        hour = (hour + 1) % 24
    return f"{hour:02d}:{minute:02d}"


def _build_drive_guidance(duration_hr: float, avoid_night_driving: bool = True) -> dict[str, Any]:
    if duration_hr <= 3.5:
        start_hour = 7.0
    elif duration_hr <= 6.5:
        start_hour = 6.3
    else:
        start_hour = 5.8

    breaks: list[dict[str, Any]] = []
    elapsed = 2.0
    while elapsed < duration_hr:
        break_length = 20 if duration_hr > 6 and elapsed >= 4 else 15
        breaks.append(
            {
                "after_drive_hours": round(elapsed, 1),
                "break_minutes": break_length,
                "break_time": _hour_label(start_hour + elapsed),
            }
        )
        elapsed += 2.0

    if duration_hr >= 5.0:
        lunch_time = _hour_label(start_hour + min(duration_hr * 0.55, duration_hr - 1))
        breaks.append(
            {
                "after_drive_hours": round(duration_hr * 0.55, 1),
                "break_minutes": 35,
                "break_time": lunch_time,
                "type": "meal_break",
            }
        )

    if duration_hr >= 9:
        night_risk = "High risk of night driving if delayed; consider split stay."
    elif duration_hr >= 6:
        night_risk = "Medium risk of entering city traffic after dark."
    else:
        night_risk = "Low risk; daytime completion is practical."

    return {
        "recommended_start_time": _hour_label(start_hour),
        "avoid_night_driving_after": "20:00" if avoid_night_driving else "22:00",
        "recommended_breaks": sorted(breaks, key=lambda row: row.get("after_drive_hours", 0.0)),
        "night_driving_risk": night_risk,
    }


def _reorder_via_points(
    via_geos: list[dict[str, Any]],
    waypoint_order: list[int],
) -> tuple[list[dict[str, Any]], bool]:
    if len(via_geos) < 2 or not waypoint_order:
        return via_geos, False

    ordered: list[dict[str, Any]] = []
    via_count = len(via_geos)
    for point_index in waypoint_order:
        if 1 <= point_index <= via_count:
            ordered.append(via_geos[point_index - 1])

    if len(ordered) != via_count:
        return via_geos, False

    reordered = [item.get("name", "") for item in ordered] != [item.get("name", "") for item in via_geos]
    return ordered, reordered


def _build_rule_based_day_plan(
    destination: str,
    days: int,
    pace: str,
    tourist_pois: list[dict[str, Any]],
) -> list[dict[str, Any]]:
    day_items = _split_day_poi_names(
        tourist_pois,
        per_day=_daily_stop_count(pace),
        days=days,
        destination=destination,
    )

    day_plan: list[dict[str, Any]] = []
    for index in range(days):
        items = day_items[index]
        morning = items[: max(1, len(items) // 2)]
        remainder = items[max(1, len(items) // 2) :]
        afternoon = remainder[:1] if remainder else ["Local food trail"]
        evening = remainder[1:] if len(remainder) > 1 else ["Leisure walk and dinner"]

        day_plan.append(
            {
                "day": index + 1,
                "base_city": destination,
                "morning": morning,
                "afternoon": afternoon,
                "evening": evening,
                "notes": _pace_notes(pace),
            }
        )
    return day_plan


def _coerce_day_plan(base_plan: list[dict[str, Any]], target_days: int, destination: str, pace: str) -> list[dict[str, Any]]:
    if target_days <= 0:
        return []
    if not base_plan:
        return _build_rule_based_day_plan(destination=destination, days=target_days, pace=pace, tourist_pois=[])

    out: list[dict[str, Any]] = []
    for index in range(target_days):
        source = base_plan[index % len(base_plan)] if isinstance(base_plan[index % len(base_plan)], dict) else {}
        out.append(
            {
                "day": index + 1,
                "base_city": source.get("base_city") or destination,
                "morning": list(source.get("morning", [])) or [f"Explore {destination} highlights"],
                "afternoon": list(source.get("afternoon", [])) or [f"{destination} local cuisine trail"],
                "evening": list(source.get("evening", [])) or [f"{destination} evening leisure"],
                "notes": list(source.get("notes", [])) or _pace_notes(pace),
            }
        )
    return out


def generate_itinerary(payload: dict[str, Any]) -> dict[str, Any]:
    request_started = time.perf_counter()
    enable_response_cache = bool(payload.get("enable_response_cache", False))
    payload_sig = _payload_signature(payload) if enable_response_cache else ""
    if enable_response_cache:
        cached = _itinerary_cache_get(payload_sig)
        if cached is not None:
            summary = cached.setdefault("summary", {})
            summary["cache_hit"] = True
            summary["request_elapsed_sec"] = round(time.perf_counter() - request_started, 2)
            summary.setdefault("ai_planner_elapsed_sec", 0.0)
            return cached

    source = payload["source"].strip()
    destination = payload["destination"].strip()
    days = int(payload.get("days", 3))
    pace_label = payload.get("pace", "Balanced")
    pace = PACE_MAP.get(pace_label, "balanced")
    via_cities = _parse_via_cities(payload.get("via_cities", []))
    via_city_stays = _parse_via_city_stays(payload.get("via_city_stays", []))
    requested_via_days_total = 0
    optimize_waypoints = bool(payload.get("optimize_waypoints", True))

    source_geo = geocode_place(source)
    destination_geo = geocode_place(destination)
    if not source_geo or not destination_geo:
        raise RuntimeError("Could not geocode source/destination. Please use a clearer city name.")

    warnings: list[str] = []

    via_geos: list[dict[str, Any]] = []
    for city in via_cities:
        city_geo = geocode_place(city)
        if city_geo:
            via_geos.append(city_geo)
            requested_via_days_total += via_city_stays.get(_city_stay_key(city), 0)
        else:
            warnings.append(f"Could not map via city '{city}'. It was skipped.")

    route = route_between(
        (source_geo["lat"], source_geo["lon"]),
        (destination_geo["lat"], destination_geo["lon"]),
        via_points=[(row["lat"], row["lon"]) for row in via_geos],
        optimize_waypoints=optimize_waypoints,
    )
    via_geos, optimized_order_changed = _reorder_via_points(via_geos, route.get("waypoint_order", []))
    distance_km = round(route["distance_km"], 1)
    duration_hr = round(route["duration_hr"], 1)
    selected_days = days
    recommended_days = _recommend_trip_days(duration_hr, len(via_geos), pace, requested_via_days_total=requested_via_days_total)
    day_fit = _day_fit(selected_days, recommended_days)
    planned_days = selected_days
    if via_geos and selected_days < recommended_days:
        planned_days = recommended_days

    quick_mode = bool(payload.get("quick_mode", True))
    route_samples = 5 if quick_mode else 8
    route_food_limit = 12 if quick_mode else 18
    route_service_limit = 10 if quick_mode else 14
    city_limit = 12 if quick_mode else 20
    hotel_limit = 10 if quick_mode else 12
    enable_rag_enrichment = bool(payload.get("enable_rag_enrichment", True))
    enable_quality_refine = bool(payload.get("enable_quality_refine", False))

    month_key = ""
    start_date = payload.get("start_date")
    if start_date:
        try:
            month_key = date.fromisoformat(start_date).strftime("%Y-%m")
        except ValueError:
            month_key = ""

    drive_guidance = _build_drive_guidance(duration_hr, avoid_night_driving=bool(payload.get("avoid_night_driving", True)))

    base_specs: list[tuple[str, Any, tuple[Any, ...], dict[str, Any]]] = [
        (
            "tourist_pois",
            query_city_pois,
            (destination_geo["lat"], destination_geo["lon"]),
            {
                "selector": '"tourism"~"attraction|museum|viewpoint|theme_park|zoo"',
                "radius_m": 10000,
                "limit": city_limit,
            },
        ),
        (
            "hotels",
            query_city_pois,
            (destination_geo["lat"], destination_geo["lon"]),
            {
                "selector": '"tourism"~"hotel|guest_house|hostel"',
                "radius_m": 9000,
                "limit": hotel_limit,
            },
        ),
        (
            "food_stops",
            query_pois_along_route,
            (route["polyline"],),
            {
                "selector": '"amenity"~"restaurant|cafe|fast_food"',
                "radius_m": 3000,
                "route_samples": route_samples,
                "limit": route_food_limit,
                "include_endpoints": False,
            },
        ),
        (
            "hospitals",
            query_pois_along_route,
            (route["polyline"],),
            {
                "selector": '"amenity"~"hospital|clinic"',
                "radius_m": 4500,
                "route_samples": route_samples,
                "limit": route_service_limit,
                "include_endpoints": False,
            },
        ),
        (
            "repairs",
            query_pois_along_route,
            (route["polyline"],),
            {
                "selector": '"shop"="car_repair"',
                "radius_m": 4500,
                "route_samples": route_samples,
                "limit": route_service_limit,
                "include_endpoints": False,
            },
        ),
        (
            "fuel_stops",
            query_pois_along_route,
            (route["polyline"],),
            {
                "selector": '"amenity"="fuel"',
                "radius_m": 4500,
                "route_samples": route_samples,
                "limit": route_service_limit,
                "include_endpoints": False,
            },
        ),
    ]
    fetched, new_warnings = _parallel_fetch(base_specs)
    warnings.extend(new_warnings)
    tourist_pois = fetched.get("tourist_pois", [])
    hotels = fetched.get("hotels", [])
    food_stops = fetched.get("food_stops", [])
    hospitals = fetched.get("hospitals", [])
    repairs = fetched.get("repairs", [])
    fuel_stops = fetched.get("fuel_stops", [])

    food_stops = _filter_enroute_points(food_stops, source_geo, destination_geo, distance_km)
    hospitals = _filter_enroute_points(hospitals, source_geo, destination_geo, distance_km)
    repairs = _filter_enroute_points(repairs, source_geo, destination_geo, distance_km)
    fuel_stops = _filter_enroute_points(fuel_stops, source_geo, destination_geo, distance_km)
    food_stops = _enrich_food_points(food_stops)

    via_city_recommendations: list[dict[str, Any]] = []
    avg_leg_hr = duration_hr / max(1, len(via_geos) + 1)
    via_specs: list[tuple[str, Any, tuple[Any, ...], dict[str, Any]]] = []
    for idx, city_geo in enumerate(via_geos):
        via_specs.append(
            (
                f"via_{idx}_spots",
                query_city_pois,
                (city_geo["lat"], city_geo["lon"]),
                {
                    "selector": '"tourism"~"attraction|museum|viewpoint|theme_park|zoo"',
                    "radius_m": 9000,
                    "limit": 8 if quick_mode else 12,
                },
            )
        )
        via_specs.append(
            (
                f"via_{idx}_hotels",
                query_city_pois,
                (city_geo["lat"], city_geo["lon"]),
                {
                    "selector": '"tourism"~"hotel|guest_house|hostel"',
                    "radius_m": 8000,
                    "limit": 7 if quick_mode else 10,
                },
            )
        )
    via_fetched, via_warnings = _parallel_fetch(via_specs)
    warnings.extend(via_warnings)

    for idx, city_geo in enumerate(via_geos):
        city_name = _short_name(str(city_geo.get("name") or "Via city"))
        city_spots = via_fetched.get(f"via_{idx}_spots", [])
        city_hotels = via_fetched.get(f"via_{idx}_hotels", [])
        requested_stay_days = max(
            via_city_stays.get(_city_stay_key(city_name), 0),
            via_city_stays.get(_city_stay_key(str(city_geo.get("name") or "")), 0),
        )

        night_halt = bool(requested_stay_days > 0 or pace in {"relaxed", "cover_all"} or avg_leg_hr >= 4.0 or len(city_spots) >= 4)
        if requested_stay_days > 0:
            halt_reason = f"You requested {requested_stay_days} day(s) in this city. Plan includes local sightseeing and stay."
        else:
            halt_reason = (
                "Night halt suggested due to drive length and sightseeing opportunities."
                if night_halt
                else "Short sightseeing stop suggested; overnight stay optional."
            )

        via_city_recommendations.append(
            {
                "city": city_name,
                "tourist_spots": city_spots,
                "hotels": city_hotels,
                "recommended_night_halt": night_halt,
                "recommended_stay_nights": requested_stay_days if requested_stay_days > 0 else (1 if night_halt else 0),
                "planned_stay_days": requested_stay_days if requested_stay_days > 0 else (1 if night_halt else 0),
                "reason": halt_reason,
            }
        )

    via_consumed_days = sum(max(1, int(row.get("recommended_stay_nights", 0))) for row in via_city_recommendations)
    destination_stay_nights = max(1, planned_days - via_consumed_days)
    city_recommendations = [
        *via_city_recommendations,
        {
            "city": _short_name(destination),
            "tourist_spots": tourist_pois,
            "hotels": hotels,
            "recommended_night_halt": True,
            "recommended_stay_nights": destination_stay_nights,
            "planned_stay_days": destination_stay_nights,
            "reason": "Primary sightseeing city. Keep this as the main stay base.",
        },
    ]

    via_city_labels = [_short_name(str(row.get("name") or "")) for row in via_geos]
    rag_insights: list[dict[str, Any]] = []
    rag_context = ""
    if enable_rag_enrichment:
        rag_insights = retrieve_india_context(
            source=source,
            destination=destination,
            via_cities=via_city_labels,
            interests=[str(item) for item in payload.get("interests", []) if str(item).strip()],
            month_key=month_key,
            top_k=4 if quick_mode else 6,
        )
        rag_context = build_rag_context_text(rag_insights, limit=4)

    day_plan = _build_rule_based_day_plan(destination, planned_days, pace, tourist_pois)
    planner_model = "rule-based"
    ai_planner_elapsed_sec = 0.0
    if via_city_recommendations:
        day_plan = _build_multicity_day_plan(
            source=source,
            destination=destination,
            pace=pace,
            planned_days=planned_days,
            via_city_recommendations=via_city_recommendations,
            destination_pois=tourist_pois,
        )
        planner_model = "rule-based-multicity"
        if bool(payload.get("enable_local_llm", False)):
            warnings.append("Local LLM planner currently optimizes destination-only day plans. Used deterministic multi-city planner.")
    elif bool(payload.get("enable_local_llm", False)):
        llm_started = time.perf_counter()
        llm_pref = str(payload.get("local_llm_model", "auto"))
        use_onnx_runtime = bool(payload.get("use_onnx_runtime", False))
        llm_kv_key = f"{source}|{destination}|{planned_days}|{pace}|{'|'.join(via_city_labels)}|{month_key}"
        llm_pois = tourist_pois[: (10 if quick_mode else 20)]

        def _call_planner(
            selected_model: str,
            selected_tokens: int,
            selected_temperature: float,
            selected_timeout: int,
            kv_suffix: str,
            draft: list[dict[str, Any]] | None = None,
        ) -> list[dict[str, Any]]:
            nonlocal use_onnx_runtime
            try:
                return generate_day_plan_with_gemma(
                    payload=payload,
                    destination=destination,
                    days=planned_days,
                    pace=pace,
                    tourist_pois=llm_pois,
                    rag_context=rag_context,
                    draft_day_plan=draft,
                    model_name=selected_model,
                    timeout_sec=selected_timeout,
                    kv_cache_key=f"{llm_kv_key}|{kv_suffix}",
                    max_tokens=selected_tokens,
                    temperature=selected_temperature,
                    use_onnx_runtime=use_onnx_runtime,
                )
            except Exception:
                if not use_onnx_runtime:
                    raise
                # Keep ONNX optional: if unavailable or misconfigured, retry on Ollama immediately.
                warnings.append("ONNX runtime backend unavailable. Retrying with Ollama backend.")
                use_onnx_runtime = False
                return generate_day_plan_with_gemma(
                    payload=payload,
                    destination=destination,
                    days=planned_days,
                    pace=pace,
                    tourist_pois=llm_pois,
                    rag_context=rag_context,
                    draft_day_plan=draft,
                    model_name=selected_model,
                    timeout_sec=selected_timeout,
                    kv_cache_key=f"{llm_kv_key}|{kv_suffix}",
                    max_tokens=selected_tokens,
                    temperature=selected_temperature,
                    use_onnx_runtime=False,
                )

        if enable_quality_refine:
            fast_model = _dedupe_models([FAST_LOCAL_LLM_MODEL, "gemma3:1b"])[0]
            quality_model = _quality_refine_model(llm_pref)
            try:
                day_plan = _call_planner(
                    selected_model=fast_model,
                    selected_tokens=170 if quick_mode else 220,
                    selected_temperature=0.2,
                    selected_timeout=_llm_timeout_for_model(fast_model, quick_mode=True),
                    kv_suffix="fast",
                )
                planner_model = fast_model
                if quality_model != fast_model:
                    try:
                        refined = _call_planner(
                            selected_model=quality_model,
                            selected_tokens=240 if quick_mode else 320,
                            selected_temperature=0.25,
                            selected_timeout=_llm_timeout_for_model(quality_model, quick_mode=quick_mode),
                            kv_suffix="quality",
                            draft=day_plan,
                        )
                        day_plan = refined
                        planner_model = f"{fast_model}->{quality_model}"
                    except Exception:
                        warnings.append(f"Quality refinement model {quality_model} unavailable. Kept fast draft from {fast_model}.")
            except Exception:
                warnings.append(f"Fast planner model {fast_model} unavailable. Falling back to configured candidates.")
                enable_quality_refine = False

        if not enable_quality_refine:
            model_candidates = _llm_model_candidates(llm_pref)
            llm_success = False
            for idx, model_name in enumerate(model_candidates):
                try:
                    day_plan = _call_planner(
                        selected_model=model_name,
                        selected_tokens=210 if quick_mode else 320,
                        selected_temperature=0.25,
                        selected_timeout=_llm_timeout_for_model(model_name, quick_mode=quick_mode),
                        kv_suffix=model_name,
                    )
                    planner_model = model_name
                    llm_success = True
                    if idx > 0:
                        warnings.append(f"Primary LLM unavailable; used fallback model {model_name}.")
                    break
                except Exception:
                    continue
            if not llm_success:
                warnings.append("Local LLM planner unavailable. Used deterministic planner as fallback.")
        ai_planner_elapsed_sec = round(time.perf_counter() - llm_started, 2)

    if day_plan:
        day_plan[0]["notes"] = [
            *day_plan[0].get("notes", []),
            f"Start road journey around {drive_guidance['recommended_start_time']} to maximize daylight.",
            f"Avoid unknown stretches after {drive_guidance['avoid_night_driving_after']}.",
        ]
        for insight in rag_insights[:2]:
            title = str(insight.get("title", "")).strip()
            content = str(insight.get("content", "")).strip()
            if title and content:
                day_plan[0]["notes"].append(f"India insight: {title} - {content}")

    user_day_plan = _coerce_day_plan(day_plan, target_days=selected_days, destination=destination, pace=pace)
    recommended_day_plan = _coerce_day_plan(day_plan, target_days=recommended_days, destination=destination, pace=pace)

    route_chain = " -> ".join([source, *via_city_labels, destination]) if via_city_labels else f"{source} to {destination}"
    route_points = [
        {"name": _short_name(source), "lat": source_geo["lat"], "lon": source_geo["lon"]},
        *[
            {"name": _short_name(str(row.get("name") or "")), "lat": row["lat"], "lon": row["lon"]}
            for row in via_geos
        ],
        {"name": _short_name(destination), "lat": destination_geo["lat"], "lon": destination_geo["lon"]},
    ]
    travel_options = _build_travel_options(route_points, distance_km=distance_km, duration_hr=duration_hr, pace=pace)
    request_elapsed_sec = round(time.perf_counter() - request_started, 2)

    output = {
        "summary": {
            "route_overview": route_chain,
            "pace": pace,
            "distance_km": distance_km,
            "road_time_hr": duration_hr,
            "best_transport_mode": travel_options["overall_recommendation"],
            "trip_month": month_key,
            "planner_model": planner_model,
            "selected_trip_days": selected_days,
            "recommended_trip_days": recommended_days,
            "estimated_trip_days": planned_days,
            "day_fit_status": day_fit["status"],
            "day_fit_message": day_fit["message"],
            "recommended_start_time": drive_guidance["recommended_start_time"],
            "avoid_night_driving_after": drive_guidance["avoid_night_driving_after"],
            "recommended_breaks": drive_guidance["recommended_breaks"],
            "night_driving_risk": drive_guidance["night_driving_risk"],
            "via_cities": via_city_labels,
            "optimized_via_order_applied": bool(route.get("optimization_used") and optimized_order_changed),
            "transport_segments": len(travel_options.get("segments", [])),
            "rag_enabled": enable_rag_enrichment,
            "rag_insights_count": len(rag_insights),
            "quality_refine_enabled": enable_quality_refine,
            "ai_planner_elapsed_sec": ai_planner_elapsed_sec,
            "request_elapsed_sec": request_elapsed_sec,
            "cache_hit": False,
        },
        "day_plan": day_plan,
        "user_day_plan": user_day_plan,
        "recommended_day_plan": recommended_day_plan,
        "travel_options": travel_options,
        "stops_between": {
            "food": food_stops,
            "hospitals": hospitals,
            "repair_shops": repairs,
            "fuel_stations": fuel_stops,
        },
        "destination_recommendations": {
            "hotels": hotels,
            "tourist_spots": tourist_pois,
        },
        "city_recommendations": city_recommendations,
        "safety_and_help": {
            "hospital_strategy": [
                "Keep nearest hospital shortlist before long drives.",
                "Carry basic first-aid and emergency contacts.",
            ],
            "vehicle_repair_strategy": [
                "Inspect tire pressure and engine oil before departure.",
                "Save 2 nearby repair points every 200 km of route.",
            ],
            "avoidance_tips": [
                "Avoid unknown stretches late at night.",
                "Prefer toll highways and lit fuel stops.",
            ],
        },
        "traffic_strategy": {
            "avoid_peak_windows": ["08:00-10:30", "17:30-20:30"],
            "if_stuck_then": [
                "Take 20-minute meal or rest break instead of idling.",
                "Re-evaluate ETA and skip low-priority stops.",
            ],
        },
        "local_knowledge": rag_insights,
        "service_warnings": warnings,
        "map": {
            "source": source_geo,
            "destination": destination_geo,
            "via_points": via_geos,
            "route_polyline": route["polyline"],
        },
    }
    if enable_response_cache:
        _itinerary_cache_set(payload_sig, output)
    return output
