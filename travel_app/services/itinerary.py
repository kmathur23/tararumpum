from __future__ import annotations

from datetime import date
from typing import Any

from travel_app.services.gemma_planner import OLLAMA_MODEL, generate_day_plan_with_gemma
from travel_app.services.open_data import geocode_place, query_city_pois, query_pois_along_route, route_between

PACE_MAP = {
    "Relaxed": "relaxed",
    "Balanced": "balanced",
    "Cover all tourist spots": "cover_all",
}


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


def generate_itinerary(payload: dict[str, Any]) -> dict[str, Any]:
    source = payload["source"].strip()
    destination = payload["destination"].strip()
    days = int(payload.get("days", 3))
    pace_label = payload.get("pace", "Balanced")
    pace = PACE_MAP.get(pace_label, "balanced")

    source_geo = geocode_place(source)
    destination_geo = geocode_place(destination)
    if not source_geo or not destination_geo:
        raise RuntimeError("Could not geocode source/destination. Please use a clearer city name.")

    route = route_between((source_geo["lat"], source_geo["lon"]), (destination_geo["lat"], destination_geo["lon"]))
    distance_km = round(route["distance_km"], 1)
    duration_hr = round(route["duration_hr"], 1)

    warnings: list[str] = []

    tourist_pois, warning = _safe_fetch(
        "Tourist spots",
        query_city_pois,
        destination_geo["lat"],
        destination_geo["lon"],
        selector='"tourism"~"attraction|museum|viewpoint|theme_park|zoo"',
        radius_m=10000,
        limit=20,
    )
    if warning:
        warnings.append(warning)

    hotels, warning = _safe_fetch(
        "Hotels",
        query_city_pois,
        destination_geo["lat"],
        destination_geo["lon"],
        selector='"tourism"~"hotel|guest_house|hostel"',
        radius_m=9000,
        limit=12,
    )
    if warning:
        warnings.append(warning)

    food_stops, warning = _safe_fetch(
        "En-route food",
        query_pois_along_route,
        route["polyline"],
        selector='"amenity"~"restaurant|cafe|fast_food"',
        radius_m=3000,
        route_samples=4,
        limit=10,
    )
    if warning:
        warnings.append(warning)

    hospitals, warning = _safe_fetch(
        "En-route hospitals",
        query_pois_along_route,
        route["polyline"],
        selector='"amenity"~"hospital|clinic"',
        radius_m=4500,
        route_samples=4,
        limit=8,
    )
    if warning:
        warnings.append(warning)

    repairs, warning = _safe_fetch(
        "En-route repair shops",
        query_pois_along_route,
        route["polyline"],
        selector='"shop"="car_repair"',
        radius_m=4500,
        route_samples=4,
        limit=8,
    )
    if warning:
        warnings.append(warning)

    day_plan = _build_rule_based_day_plan(destination, days, pace, tourist_pois)
    planner_model = "rule-based"
    if bool(payload.get("enable_local_llm", False)):
        try:
            day_plan = generate_day_plan_with_gemma(
                payload=payload,
                destination=destination,
                days=days,
                pace=pace,
                tourist_pois=tourist_pois,
            )
            planner_model = OLLAMA_MODEL
        except Exception:
            warnings.append("Gemma planner unavailable. Used deterministic planner as fallback.")

    month_key = ""
    start_date = payload.get("start_date")
    if start_date:
        try:
            month_key = date.fromisoformat(start_date).strftime("%Y-%m")
        except ValueError:
            month_key = ""

    return {
        "summary": {
            "route_overview": f"{source} to {destination}",
            "pace": pace,
            "distance_km": distance_km,
            "road_time_hr": duration_hr,
            "best_transport_mode": _suggest_transport(distance_km, pace),
            "trip_month": month_key,
            "planner_model": planner_model,
            "estimated_trip_days": days,
        },
        "day_plan": day_plan,
        "stops_between": {
            "food": food_stops,
            "hospitals": hospitals,
            "repair_shops": repairs,
        },
        "destination_recommendations": {
            "hotels": hotels,
            "tourist_spots": tourist_pois,
        },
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
        "service_warnings": warnings,
        "map": {
            "source": source_geo,
            "destination": destination_geo,
            "route_polyline": route["polyline"],
        },
    }
