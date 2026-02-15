from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
from datetime import date
from html import escape
import os
import re
import time
from typing import Any

import streamlit as st

from travel_app.core.db import (
    activate_monthly_pro,
    add_tokens,
    get_wallet_tokens,
    has_pro_for_month,
    list_business_listings,
    list_public_reviewers,
    list_recent_searches,
    save_feedback,
    save_search_history,
    upsert_reviewer_profile,
)
from travel_app.services.inspiration import build_place_cards, build_video_cards
from travel_app.services.itinerary import generate_itinerary
from travel_app.ui.common import render_logged_in_caption, render_logout_button, require_logged_in_user
from travel_app.ui.theme import apply_global_theme

try:
    import folium
    from streamlit_folium import st_folium
except Exception:
    folium = None
    st_folium = None


PENDING_HISTORY_PREFILL_KEY = "pending_history_prefill"
VIA_CITIES_SESSION_KEY = "route_via_cities_list"
VIA_STOPS_SESSION_KEY = "route_via_stops"
MAP_RENDER_COUNTER_KEY = "map_render_counter"
MAX_VIA_CITIES = 4
CURATED_DISPLAY_LIMIT = 5
FACILITY_LABELS = {
    "food": "Restaurants",
    "hospitals": "Hospitals",
    "repair_shops": "Repair Shops",
    "fuel_stations": "Fuel Stations",
}
EMBED_VIDEO_SOURCES = {"youtube_api", "youtube_web"}
LOCAL_ONLY_MODE = os.getenv("LOCAL_ONLY_MODE", "0") == "1"
LOCAL_TILE_URL = os.getenv("LOCAL_TILE_URL", "").strip()
LOCAL_TILE_ATTR = os.getenv("LOCAL_TILE_ATTR", "Local tile server")
POI_LAYER_STYLES = {
    "food": {"label": "Restaurants", "color": "#f59e0b", "prefix": "Restaurant"},
    "hospitals": {"label": "Hospitals", "color": "#ef4444", "prefix": "Hospital"},
    "repair_shops": {"label": "Repair Shops", "color": "#7c3aed", "prefix": "Repair"},
    "fuel_stations": {"label": "Fuel Stations", "color": "#2563eb", "prefix": "Fuel"},
    "hotels": {"label": "Hotels", "color": "#14b8a6", "prefix": "Hotel"},
}


def _join_key(values: list[str]) -> str:
    return "|||".join([value.strip() for value in values if str(value).strip()])


@st.cache_data(show_spinner=False, ttl=21600, max_entries=256)
def _cached_video_cards(destination: str, interests_key: str, topic_key: str, limit: int) -> tuple[list[dict[str, Any]], str]:
    interests = [item for item in interests_key.split("|||") if item]
    topic_hint = topic_key.strip()
    return build_video_cards(destination, interests, limit=limit, topic_hint=topic_hint or None)


@st.cache_data(show_spinner=False, ttl=21600, max_entries=256)
def _cached_place_cards(destination: str, place_key: str, month_key: str, limit: int) -> list[dict[str, Any]]:
    place_names = [item for item in place_key.split("|||") if item]
    return build_place_cards(destination, place_names, month_key=month_key, limit=limit)


def _is_embeddable_video(row: dict[str, Any]) -> bool:
    source = str(row.get("source", "")).strip().lower()
    url = str(row.get("url", "")).strip()
    if source in EMBED_VIDEO_SOURCES and "youtube.com/watch" in url:
        return True
    if source == "local_file" and url and os.path.isfile(url):
        return True
    return False


def _embedded_video_rows(
    destination: str,
    interests: list[str],
    topic_hint: str | None = None,
    limit: int = 4,
) -> tuple[list[dict[str, Any]], str]:
    city = destination.strip()
    if not city:
        return [], "Destination is empty."

    rows, note = _cached_video_cards(city, _join_key(interests), str(topic_hint or ""), limit=limit)
    embedded_rows = [row for row in rows if _is_embeddable_video(row)]
    if embedded_rows:
        return embedded_rows[:limit], note
    return [], "No embeddable videos available for this query right now."


def _parse_numeric(value: Any) -> float | None:
    if value is None:
        return None
    if isinstance(value, (int, float)):
        return float(value)

    text = str(value).strip()
    if not text:
        return None
    match = re.search(r"\d+(\.\d+)?", text)
    if not match:
        return None
    try:
        return float(match.group(0))
    except ValueError:
        return None


def _hotel_star_score(tags: dict[str, Any]) -> float | None:
    for key in ("stars", "hotel:stars", "official_star_rating", "rating"):
        score = _parse_numeric(tags.get(key))
        if score is not None and 0 < score <= 5:
            return round(score, 1)
    return None


def _hotel_passes_filter(item: dict[str, Any], min_stars: int) -> bool:
    if min_stars <= 0:
        return True
    tags = item.get("tags", {}) or {}
    score = _hotel_star_score(tags)
    return bool(score is not None and score >= min_stars)


def _curate_hotels(items: list[dict[str, Any]], min_stars: int, limit: int = CURATED_DISPLAY_LIMIT) -> list[dict[str, Any]]:
    rows = [row for row in items if _hotel_passes_filter(row, min_stars)]
    rows.sort(key=lambda row: _hotel_star_score((row.get("tags", {}) or {})) or 0.0, reverse=True)
    return rows[:limit]


def _curate_items(items: list[dict[str, Any]], limit: int = CURATED_DISPLAY_LIMIT) -> list[dict[str, Any]]:
    return items[:limit]


def _normalize_city(value: str) -> str:
    return " ".join(str(value).strip().split())


def _route_destination(route_overview: str) -> str:
    text = str(route_overview or "").strip()
    if not text:
        return ""
    if "->" in text:
        return text.split("->")[-1].strip()
    if " to " in text:
        return text.split(" to ")[-1].strip()
    return text


def _city_key(value: str) -> str:
    return _normalize_city(value).lower()


def _normalize_stay_days(value: Any) -> int:
    try:
        days = int(value)
    except Exception:
        days = 1
    return max(0, min(14, days))


def _set_via_stops(stops: list[dict[str, Any]]) -> None:
    cleaned: list[dict[str, Any]] = []
    seen = set()
    for item in stops:
        city = _normalize_city(str(item.get("city", "")))
        if not city:
            continue
        key = _city_key(city)
        if key in seen:
            continue
        seen.add(key)
        cleaned.append({"city": city, "days": _normalize_stay_days(item.get("days", 1))})
        if len(cleaned) >= MAX_VIA_CITIES:
            break

    st.session_state[VIA_STOPS_SESSION_KEY] = cleaned
    st.session_state[VIA_CITIES_SESSION_KEY] = [row["city"] for row in cleaned]


def _get_via_stops() -> list[dict[str, Any]]:
    raw = st.session_state.get(VIA_STOPS_SESSION_KEY)
    if not isinstance(raw, list):
        legacy = st.session_state.get(VIA_CITIES_SESSION_KEY, [])
        if isinstance(legacy, list):
            raw = [{"city": city, "days": 1} for city in legacy]
        else:
            raw = []

    out: list[dict[str, Any]] = []
    seen = set()
    for item in raw:
        city = _normalize_city(str(item.get("city", "") if isinstance(item, dict) else item))
        if not city:
            continue
        key = _city_key(city)
        if key in seen:
            continue
        seen.add(key)
        days = _normalize_stay_days(item.get("days", 1) if isinstance(item, dict) else 1)
        out.append({"city": city, "days": days})
        if len(out) >= MAX_VIA_CITIES:
            break
    return out


def _get_via_cities() -> list[str]:
    return [row["city"] for row in _get_via_stops()]


def _add_via_city(source: str, destination: str) -> None:
    new_city = _normalize_city(st.session_state.get("route_add_city_name", ""))
    if not new_city:
        return
    new_days = _normalize_stay_days(st.session_state.get("route_add_city_days", 1))

    blocked = {_city_key(source), _city_key(destination)}
    if _city_key(new_city) in blocked:
        return

    stops = _get_via_stops()
    if len(stops) >= MAX_VIA_CITIES:
        return
    if _city_key(new_city) in {_city_key(row["city"]) for row in stops}:
        return

    _set_via_stops([*stops, {"city": new_city, "days": new_days}][:MAX_VIA_CITIES])
    st.rerun()


def _remove_last_via_city() -> None:
    stops = _get_via_stops()
    if not stops:
        return
    _set_via_stops(stops[:-1])
    st.rerun()


def _clear_via_cities() -> None:
    _set_via_stops([])
    st.rerun()


def _next_map_component_key(base_key: str) -> str:
    counter = int(st.session_state.get(MAP_RENDER_COUNTER_KEY, 0)) + 1
    st.session_state[MAP_RENDER_COUNTER_KEY] = counter
    return f"{base_key}_{counter}"


def _clean_name(value: str | None) -> str:
    if not value or not value.strip() or value.lower().startswith("unnamed"):
        return "Nearby option"
    return value.strip()


def _poi_category(tags: dict[str, Any]) -> str:
    for key in ("amenity", "shop", "tourism", "healthcare"):
        value = tags.get(key)
        if value:
            return str(value).replace("_", " ").title()
    return "Point of interest"


def _poi_area(tags: dict[str, Any]) -> str:
    for key in ("addr:suburb", "addr:city", "addr:district", "addr:state", "addr:street"):
        value = tags.get(key)
        if value:
            return str(value)
    return "-"


def _pois_to_rows(pois: list[dict[str, Any]]) -> list[dict[str, Any]]:
    def _timing(tags: dict[str, Any]) -> str:
        hours = tags.get("opening_hours")
        if hours:
            return str(hours)
        return "Hours not listed"

    def _highlights(tags: dict[str, Any]) -> str:
        for key in ("cuisine", "diet:vegetarian", "wheelchair", "internet_access", "phone", "website"):
            value = tags.get(key)
            if value:
                return f"{key.replace(':', ' ').replace('_', ' ').title()}: {value}"
        return "Popular local option"

    def _quality(tags: dict[str, Any]) -> str:
        stars = _hotel_star_score(tags)
        if stars is not None:
            return f"{stars:.1f} star"
        rating = tags.get("rating")
        if rating:
            return f"Rating: {rating}"
        return "Standard listing"

    def _dishes(tags: dict[str, Any], category: str) -> str:
        if "restaurant" not in category.lower() and "cafe" not in category.lower() and "fast food" not in category.lower():
            return "-"
        values = tags.get("recommended_dishes")
        if isinstance(values, list):
            readable = [str(item).strip() for item in values if str(item).strip()]
            if readable:
                return ", ".join(readable[:3])
        cuisine = tags.get("cuisine")
        if cuisine:
            return f"Try local {str(cuisine).replace(';', ', ')}"
        return "Ask for local specialty"

    rows = []
    for item in pois:
        tags = item.get("tags", {}) or {}
        category = _poi_category(tags)
        rows.append(
            {
                "name": _clean_name(item.get("name")),
                "type": category,
                "area": _poi_area(tags),
                "timing": _timing(tags),
                "highlights": _highlights(tags),
                "recommended_dishes": _dishes(tags, category),
                "quality": _quality(tags),
            }
        )
    return rows


def _limit_for_plan(items: list[Any], has_pro_plan: bool, free_limit: int) -> list[Any]:
    return items if has_pro_plan else items[:free_limit]


def _apply_pending_history_prefill() -> None:
    pending = st.session_state.pop(PENDING_HISTORY_PREFILL_KEY, None)
    if not isinstance(pending, dict):
        return

    source = pending.get("source")
    destination = pending.get("destination")
    days = pending.get("days")
    start_date = pending.get("start_date")

    if isinstance(source, str) and source.strip():
        st.session_state["route_source"] = source.strip()
    if isinstance(destination, str) and destination.strip():
        st.session_state["route_destination"] = destination.strip()

    if days is not None:
        try:
            st.session_state["pref_days"] = int(days)
        except Exception:
            pass

    if isinstance(start_date, str) and start_date:
        try:
            st.session_state["pref_start_day"] = date.fromisoformat(start_date)
        except Exception:
            pass

    via_payload = pending.get("via_city_stays")
    if isinstance(via_payload, list):
        _set_via_stops(
            [
                {"city": _normalize_city(str(row.get("city", ""))), "days": _normalize_stay_days(row.get("days", 1))}
                for row in via_payload
                if isinstance(row, dict) and _normalize_city(str(row.get("city", "")))
            ]
        )
    else:
        via_cities = pending.get("via_cities", [])
        if isinstance(via_cities, list):
            _set_via_stops(
                [{"city": _normalize_city(str(city)), "days": 1} for city in via_cities if _normalize_city(str(city))]
            )
        else:
            _set_via_stops([])


def _add_point(points: list[tuple[float, float]], lat: Any, lon: Any) -> None:
    if isinstance(lat, (int, float)) and isinstance(lon, (int, float)):
        points.append((float(lat), float(lon)))


def _fit_route_bounds(map_obj: Any, points: list[tuple[float, float]]) -> None:
    if not points:
        return
    if len(points) == 1:
        map_obj.location = [points[0][0], points[0][1]]
        map_obj.zoom_start = 8
        return

    lats = [point[0] for point in points]
    lons = [point[1] for point in points]
    map_obj.fit_bounds([[min(lats), min(lons)], [max(lats), max(lons)]], padding=(80, 80), max_zoom=8)


def _add_poi_layer(
    map_obj: Any,
    layer_name: str,
    points: list[dict[str, Any]],
    color: str,
    prefix: str,
    all_bounds_points: list[tuple[float, float]],
) -> None:
    feature_group = folium.FeatureGroup(name=f"{layer_name} ({len(points)})", show=True)

    for point in points:
        lat = point.get("lat")
        lon = point.get("lon")
        if not isinstance(lat, (int, float)) or not isinstance(lon, (int, float)):
            continue

        tags = point.get("tags", {}) or {}
        popup = (
            f"<b>{prefix}:</b> {_clean_name(point.get('name'))}<br>"
            f"{_poi_category(tags)}<br>"
            f"Area: {_poi_area(tags)}"
        )

        folium.CircleMarker(
            location=[lat, lon],
            radius=6,
            color=color,
            fill=True,
            fill_color=color,
            fill_opacity=0.8,
            weight=2,
            popup=popup,
            tooltip=f"{prefix}: {_clean_name(point.get('name'))}",
        ).add_to(feature_group)

        _add_point(all_bounds_points, lat, lon)

    feature_group.add_to(map_obj)


def _map_legend_html() -> str:
    rows = [
        (
            style["label"],
            style["color"],
        )
        for style in (
            POI_LAYER_STYLES["food"],
            POI_LAYER_STYLES["hospitals"],
            POI_LAYER_STYLES["repair_shops"],
            POI_LAYER_STYLES["fuel_stations"],
            POI_LAYER_STYLES["hotels"],
        )
    ]
    row_html = "".join(
        [
            (
                "<div style='display:flex;align-items:center;gap:8px;margin:3px 0;'>"
                f"<span style='display:inline-block;width:11px;height:11px;border-radius:50%;background:{color};border:1px solid #1f2937;'></span>"
                f"<span>{label}</span></div>"
            )
            for label, color in rows
        ]
    )
    return (
        "<div style='position: fixed; bottom: 38px; left: 44px; z-index: 9999; "
        "background: rgba(255,255,255,0.95); border: 1px solid #d1d5db; border-radius: 10px; "
        "padding: 10px 12px; font-size: 12px; color: #111827; box-shadow: 0 3px 8px rgba(0,0,0,0.16);'>"
        "<div style='font-weight:700;margin-bottom:6px;'>Map legend</div>"
        f"{row_html}"
        "</div>"
    )


def _render_main_preferences(user_id: int, in_sidebar: bool = False) -> dict[str, Any]:
    ui = st.sidebar if in_sidebar else st
    ui.subheader("Trip setup")
    with ui.container(border=True):
        pace = ui.selectbox("Trip style", ["Relaxed", "Balanced", "Cover all tourist spots"], index=1)
        start_day = ui.date_input("Start date", value=date.today(), key="pref_start_day")
        days = ui.slider("Days", 1, 14, 5, key="pref_days")
        travel_mode = ui.selectbox("Transport", ["Auto", "Car", "Bike", "Train", "Bus", "Flight + Local"], index=0)

        with ui.expander("Preferences", expanded=False):
            budget_tier = ui.selectbox("Hotel budget", ["Budget", "Mid-range", "Premium"], index=1)
            interests = ui.multiselect(
                "Interests",
                ["Heritage", "Nature", "Food", "Shopping", "Spiritual", "Adventure", "Museums", "Beaches", "Nightlife"],
                default=["Food", "Heritage"],
            )
            dietary = ui.multiselect(
                "Dietary preference",
                ["Veg", "Non-veg", "Jain", "Vegan", "No preference"],
                default=["No preference"],
            )
            with_kids = ui.checkbox("Traveling with kids?")
            senior_citizens = ui.checkbox("Traveling with senior citizens?")

        # Keep technical model/routing knobs hidden from end-users.
        quick_mode = True
        use_gemma_planner = True
        llm_model_pref = "auto"
        enable_rag_enrichment = True
        enable_quality_refine = False
        enable_response_cache = True
        use_onnx_runtime = False
        ui.caption("Performance is optimized automatically. No technical setup needed.")

        month_key = start_day.strftime("%Y-%m")
        pro_enabled = has_pro_for_month(user_id, month_key)
        ui.caption(f"Month: `{month_key}`")
        ui.caption("Plan: Pro active" if pro_enabled else "Plan: Free")
        activate_key = "activate_pro_sidebar" if in_sidebar else "activate_pro_main"
        if not pro_enabled and ui.button("Activate Pro", use_container_width=True, key=activate_key):
            activate_monthly_pro(user_id, month_key)
            ui.success(f"Pro enabled for {month_key}.")
            st.rerun()

    return {
        "pace": pace,
        "travel_mode": travel_mode,
        "start_day": start_day,
        "days": days,
        "budget_tier": budget_tier,
        "interests": interests,
        "dietary": dietary,
        "with_kids": with_kids,
        "senior_citizens": senior_citizens,
        "quick_mode": quick_mode,
        "use_gemma_planner": use_gemma_planner,
        "llm_model_pref": llm_model_pref,
        "enable_rag_enrichment": enable_rag_enrichment,
        "enable_quality_refine": enable_quality_refine,
        "enable_response_cache": enable_response_cache,
        "use_onnx_runtime": use_onnx_runtime,
        "month_key": month_key,
        "has_pro": pro_enabled,
    }


def _render_result_filters(in_sidebar: bool = False) -> dict[str, Any]:
    ui = st.sidebar if in_sidebar else st
    ui.subheader("Results filters")
    with ui.container(border=True):
        col1, col2, col3 = ui.columns([1.0, 1.9, 0.8])
        with col1:
            hotel_choice = ui.selectbox(
                "Hotel quality",
                ["Any", "3+ star", "4+ star", "5 star"],
                index=0,
                key="flt_hotel_quality",
            )
        with col2:
            selected_overlays = ui.multiselect(
                "Map/list overlays",
                options=list(FACILITY_LABELS.values()),
                default=list(FACILITY_LABELS.values()),
                key="flt_facility_overlays",
            )
        with col3:
            inline_map = ui.toggle("Show route map", value=True, key="flt_inline_map")

        ui.caption("Display mode is curated to top 5 options per section.")

    minimum_stars = 0
    if hotel_choice == "3+ star":
        minimum_stars = 3
    elif hotel_choice == "4+ star":
        minimum_stars = 4
    elif hotel_choice == "5 star":
        minimum_stars = 5

    selected_keys = [key for key, label in FACILITY_LABELS.items() if label in selected_overlays]
    if not selected_keys:
        selected_keys = list(FACILITY_LABELS.keys())

    return {
        "minimum_hotel_stars": minimum_stars,
        "facility_keys": selected_keys,
        "inline_map": inline_map,
    }


def _render_route_input_and_generate(user_id: int, prefs: dict[str, Any], in_sidebar: bool = False) -> None:
    ui = st.sidebar if in_sidebar else st
    recent = list_recent_searches(user_id, limit=3)
    if recent:
        ui.caption("Recent searches")
        recent_map = {
            f"{item.get('source')} -> {item.get('destination')}": item
            for item in recent
            if item.get("source") and item.get("destination")
        }
        labels = ["Select"] + list(recent_map.keys())
        picked = ui.selectbox("Load recent", labels, key="recent_pick")
        if picked != "Select" and ui.button("Load selected route", use_container_width=True, key="recent_load_btn"):
            item = recent_map[picked]
            st.session_state[PENDING_HISTORY_PREFILL_KEY] = {
                "source": item.get("source", ""),
                "destination": item.get("destination", ""),
                "days": item.get("days") or prefs["days"],
                "start_date": str(item.get("start_date") or ""),
            }
            st.rerun()

    ui.subheader("Plan your route")
    with ui.container(border=True):
        source = ui.text_input("Source city", placeholder="e.g., Bengaluru", key="route_source")
        destination = ui.text_input("Destination city", placeholder="e.g., Mysuru", key="route_destination")

        notes = ui.text_area(
            "Special preferences",
            placeholder="Family-friendly stops, avoid late-night travel, specific cuisines, etc.",
            key="route_notes",
            height=90 if in_sidebar else None,
        )
        ui.markdown("**Multi-city route (optional)**")
        via_input_col, days_col = ui.columns([1.5, 1.0])
        with via_input_col:
            ui.text_input(
                "Add intermediate city",
                placeholder="e.g., Ramanagara",
                key="route_add_city_name",
                label_visibility="collapsed",
            )
        with days_col:
            ui.number_input(
                "Days",
                min_value=0,
                max_value=14,
                value=int(st.session_state.get("route_add_city_days", 1) or 1),
                step=1,
                key="route_add_city_days",
                help="Set days to spend in this city (0 = transit halt).",
            )
        add_col, remove_col, clear_col = ui.columns(3)
        with add_col:
            if ui.button("Add", key="route_add_city_btn", use_container_width=True):
                _add_via_city(source, destination)
        with remove_col:
            if ui.button("Undo", key="route_undo_city_btn", use_container_width=True):
                _remove_last_via_city()
        with clear_col:
            if ui.button("Clear", key="route_clear_city_btn", use_container_width=True):
                _clear_via_cities()

        via_stops = [
            row
            for row in _get_via_stops()
            if _city_key(row.get("city", "")) not in {_city_key(source), _city_key(destination)}
        ]
        via_cities = [row["city"] for row in via_stops]
        if via_stops:
            stop_tokens = [f"{row['city']} ({int(row.get('days', 1))} day)" for row in via_stops]
            ui.caption(f"Intermediate cities: {' -> '.join(stop_tokens)}")
        else:
            ui.caption("No intermediate cities selected.")
        ui.caption(f"You can add up to {MAX_VIA_CITIES} intermediate cities.")

        route_preview = " -> ".join([part for part in [source, *via_cities, destination] if _normalize_city(part)])
        if route_preview:
            ui.caption(f"Route preview: {route_preview}")

        route_options_a, route_options_b = ui.columns(2)
        with route_options_a:
            optimize_waypoints = ui.checkbox(
                "Auto-optimize via-city order for faster route",
                value=True,
                key="route_optimize_waypoints",
            )
        with route_options_b:
            avoid_night_driving = ui.checkbox(
                "Avoid night driving",
                value=True,
                key="route_avoid_night",
            )

        generate_key = "generate_itinerary_sidebar" if in_sidebar else "generate_itinerary_main"
        if ui.button("Generate itinerary", type="primary", use_container_width=True, key=generate_key):
            if not source or not destination:
                ui.error("Please enter both source and destination.")
                return

            payload = {
                "source": source,
                "destination": destination,
                "start_date": str(prefs["start_day"]),
                "days": prefs["days"],
                "pace": prefs["pace"],
                "travel_mode": prefs["travel_mode"],
                "budget_tier": prefs["budget_tier"],
                "interests": prefs["interests"],
                "dietary_preferences": prefs["dietary"],
                "with_kids": prefs["with_kids"],
                "senior_citizens": prefs["senior_citizens"],
                "quick_mode": prefs["quick_mode"],
                "enable_local_llm": prefs["use_gemma_planner"],
                "local_llm_model": prefs["llm_model_pref"],
                "enable_rag_enrichment": prefs["enable_rag_enrichment"],
                "enable_quality_refine": prefs["enable_quality_refine"],
                "enable_response_cache": prefs["enable_response_cache"],
                "use_onnx_runtime": prefs["use_onnx_runtime"],
                "extra_notes": notes,
                "country": "India",
                "via_cities": via_cities,
                "via_city_stays": via_stops,
                "optimize_waypoints": optimize_waypoints,
                "avoid_night_driving": avoid_night_driving,
            }

            with st.status("Preparing trip request...", expanded=True) as status:
                status.write("Step 1/3: Validating route and preferences.")
                progress = st.progress(6)
                phase_slot = st.empty()
                timer_slot = st.empty()
                try:
                    status.update(label="Building itinerary...", state="running")
                    request_started = time.perf_counter()
                    phase_slot.caption("Step 2/3: Fetching route, stops, and city recommendations...")
                    progress.progress(18)
                    with ThreadPoolExecutor(max_workers=1) as executor:
                        future = executor.submit(generate_itinerary, payload)
                        while not future.done():
                            elapsed_live = time.perf_counter() - request_started
                            timer_slot.caption(f"Elapsed time: {elapsed_live:.1f}s")
                            pulse = min(90, 18 + int((elapsed_live * 15) % 72))
                            progress.progress(pulse)
                            time.sleep(0.5)
                        itinerary = future.result()
                    elapsed_sec = round(time.perf_counter() - request_started, 2)
                    summary = itinerary.setdefault("summary", {})
                    summary.setdefault("request_elapsed_sec", elapsed_sec)
                    summary.setdefault("ai_planner_elapsed_sec", 0.0)
                    phase_slot.caption("Step 3/3: Saving history and finalizing your plan...")
                    progress.progress(95)
                    st.session_state["latest_plan"] = itinerary
                    st.session_state["latest_destination"] = destination
                    save_search_history(
                        user_id=user_id,
                        source=source,
                        destination=destination,
                        start_date=str(prefs["start_day"]),
                        days=int(prefs["days"]),
                    )
                    progress.progress(100)
                    timer_slot.caption(
                        f"Completed in {summary.get('request_elapsed_sec')}s "
                        f"(planning engine: {summary.get('ai_planner_elapsed_sec')}s)"
                    )
                    status.update(label="Itinerary ready", state="complete")
                except Exception as exc:
                    status.update(label="Generation failed", state="error")
                    st.error(f"Failed to generate itinerary: {exc}")


def _select_stops_for_display(plan: dict[str, Any], facility_keys: list[str]) -> dict[str, list[dict[str, Any]]]:
    stops = plan.get("stops_between", {})
    selected: dict[str, list[dict[str, Any]]] = {}
    for key in FACILITY_LABELS:
        if key not in facility_keys:
            selected[key] = []
            continue
        selected[key] = _curate_items(stops.get(key, []), limit=CURATED_DISPLAY_LIMIT)
    return selected


def _render_route_service_tables(stop_sets: dict[str, list[dict[str, Any]]]) -> None:
    available_keys = [key for key in FACILITY_LABELS if stop_sets.get(key)]
    if not available_keys:
        st.caption("No service points available for the selected overlays.")
        return

    tabs = st.tabs([FACILITY_LABELS[key] for key in available_keys])
    for idx, key in enumerate(available_keys):
        with tabs[idx]:
            st.dataframe(_pois_to_rows(stop_sets.get(key, [])), use_container_width=True, hide_index=True)


def _render_transport_sections(plan: dict[str, Any]) -> None:
    travel_data = plan.get("travel_options", {}) or {}
    segments = travel_data.get("segments", [])
    if not segments:
        st.caption("No segmented travel options available.")
        return

    st.subheader("Travel options by segment")
    for idx, segment in enumerate(segments, start=1):
        with st.container(border=True):
            h1, h2, h3, h4 = st.columns([1.4, 0.65, 0.65, 0.9])
            h1.markdown(f"**{idx}. {segment.get('from_city', '-')} -> {segment.get('to_city', '-')}**")
            h2.metric("Distance", f"{segment.get('distance_km', '-')} km")
            h3.metric("Road", segment.get("road_duration_text", "-"))
            h4.metric("Optimal", segment.get("optimal_mode", "-"))

            option_rows = []
            for row in segment.get("options", []):
                option_rows.append(
                    {
                        "mode": row.get("mode"),
                        "duration": row.get("duration_text"),
                        "pickup": row.get("pickup_point"),
                        "drop": row.get("drop_point"),
                        "notes": row.get("notes"),
                    }
                )
            st.dataframe(option_rows, use_container_width=True, hide_index=True)


def _render_local_knowledge(plan: dict[str, Any], show_title: bool = True) -> None:
    summary = plan.get("summary", {}) or {}
    route_label = str(summary.get("route_overview", "")).strip()

    route_cities: list[str] = []
    if "->" in route_label:
        route_cities = [_normalize_city(part) for part in route_label.split("->")]
    elif re.search(r"\bto\b", route_label, flags=re.IGNORECASE):
        route_cities = [_normalize_city(part) for part in re.split(r"\bto\b", route_label, maxsplit=1, flags=re.IGNORECASE)]

    for city in summary.get("via_cities", []) or []:
        clean_city = _normalize_city(str(city))
        if clean_city:
            route_cities.append(clean_city)

    unique_cities: list[str] = []
    seen_cities = set()
    for city in route_cities:
        if not city:
            continue
        key = city.lower()
        if key in seen_cities:
            continue
        seen_cities.add(key)
        unique_cities.append(city)

    rows = plan.get("local_knowledge", [])
    if not rows or not unique_cities:
        st.caption("No route-specific local road insights were retrieved for this route.")
        return

    def _is_route_specific(item: dict[str, Any]) -> bool:
        tags = item.get("tags", [])
        tag_blob = " ".join([str(tag) for tag in tags]) if isinstance(tags, list) else str(tags or "")
        haystack = " ".join(
            [
                str(item.get("title", "")),
                str(item.get("content", "")),
                str(item.get("source", "")),
                tag_blob,
            ]
        ).lower()
        if not haystack:
            return False

        for city in unique_cities:
            city_lower = city.lower()
            if city_lower and city_lower in haystack:
                return True
            for token in re.findall(r"[a-z0-9]+", city_lower):
                if len(token) < 4:
                    continue
                if re.search(rf"\b{re.escape(token)}\b", haystack):
                    return True
        return False

    rows = [row for row in rows if _is_route_specific(row)]
    if not rows:
        st.caption("No route-specific insights matched this exact route.")
        return

    if show_title:
        st.markdown("**Local road insights**")
    for item in rows[:5]:
        title = str(item.get("title", "Insight")).strip()
        content = str(item.get("content", "")).strip()
        source = str(item.get("source", "")).strip()
        with st.container(border=True):
            st.caption(title)
            if content:
                st.write(content)
            if source:
                st.caption(f"Source: {source}")


def _city_stay_lookup(plan: dict[str, Any]) -> dict[str, int]:
    rows = plan.get("city_recommendations", [])
    lookup: dict[str, int] = {}
    for row in rows:
        city = _normalize_city(str(row.get("city", ""))).lower()
        if not city:
            continue
        lookup[city] = int(row.get("planned_stay_days", row.get("recommended_stay_nights", 0)) or 0)
    return lookup


def _optimal_transport_option(segment: dict[str, Any]) -> dict[str, Any] | None:
    options = segment.get("options", [])
    if not isinstance(options, list) or not options:
        return None
    for option in options:
        if bool(option.get("is_optimal")):
            return option
    return options[0]


def _segment_option_for_mode(segment: dict[str, Any], mode_key: str) -> dict[str, Any] | None:
    options = segment.get("options", [])
    if not isinstance(options, list):
        return None
    mode_lower = mode_key.strip().lower()
    for option in options:
        mode_text = str(option.get("mode", "")).strip().lower()
        if mode_text.startswith(mode_lower):
            return option
    return None


def _render_mode_timeline(
    nodes: list[dict[str, str]],
    line_color: str,
    heading: str,
    break_markers: list[dict[str, Any]] | None = None,
    safety_notes: list[str] | None = None,
) -> None:
    if not nodes:
        return

    min_width = max(860, len(nodes) * 210)
    node_html: list[str] = []
    for idx, node in enumerate(nodes):
        card = (
            "<div style='width:170px;min-height:74px;background:#ffffff;border:1px solid #d1d5db;border-radius:10px;"
            "padding:8px 10px;box-shadow:0 4px 10px rgba(15,23,42,0.08);'>"
            f"<div style='font-weight:700;color:#111827;font-size:13px;line-height:1.25;'>{escape(node['subtitle'])}</div>"
            f"<div style='font-size:12px;color:#4b5563;margin-top:4px;'>{escape(node['detail'])}</div>"
            "</div>"
        )
        top_card = card if idx % 2 == 0 else "<div style='height:78px;'></div>"
        bottom_card = card if idx % 2 != 0 else "<div style='height:78px;'></div>"
        node_html.append(
            "<div style='flex:1;min-width:170px;display:flex;flex-direction:column;align-items:center;'>"
            f"{top_card}"
            "<div style='height:10px;width:2px;background:#94a3b8;'></div>"
            f"<div style='width:18px;height:18px;border-radius:50%;background:{line_color};"
            f"border:2px solid #fff;box-shadow:0 0 0 2px {line_color};'></div>"
            "<div style='height:10px;width:2px;background:#94a3b8;'></div>"
            f"{bottom_card}"
            f"<div style='margin-top:6px;font-weight:700;color:#111827;font-size:13px;'>{escape(node['title'])}</div>"
            "</div>"
        )

    break_html = ""
    if break_markers:
        chips = []
        for marker in break_markers[:6]:
            label = str(marker.get("break_time", "-"))
            mins = int(marker.get("break_minutes", 15) or 15)
            marker_type = "Meal" if marker.get("type") == "meal_break" else "Break"
            chips.append(
                "<span style='display:inline-block;padding:4px 8px;border-radius:999px;"
                "background:#fff7ed;border:1px solid #fed7aa;color:#9a3412;font-size:11px;margin-right:6px;margin-top:6px;'>"
                f"{marker_type}: {escape(label)} ({mins}m)"
                "</span>"
            )
        if chips:
            break_html = (
                "<div style='margin-top:8px;font-size:12px;color:#7c2d12;'>"
                "<b>Car break markers:</b><br>"
                + "".join(chips)
                + "</div>"
            )

    safety_html = ""
    if safety_notes:
        items = "".join([f"<li>{escape(str(note))}</li>" for note in safety_notes[:6] if str(note).strip()])
        if items:
            safety_html = (
                "<div style='margin-top:10px;font-size:12px;color:#1f2937;'>"
                "<b>On-road safety while driving:</b>"
                f"<ul style='margin:6px 0 0 18px;padding:0;'>{items}</ul>"
                "</div>"
            )

    timeline_html = (
        "<div style='overflow-x:auto;padding:8px 0 16px;'>"
        f"<div style='font-weight:700;color:#111827;font-size:14px;margin:2px 0 8px;'>{escape(heading)}</div>"
        f"<div style='position:relative;min-width:{min_width}px;padding:0 10px;'>"
        f"<div style='position:absolute;left:34px;right:34px;top:97px;height:4px;background:{line_color};border-radius:999px;opacity:0.35;'></div>"
        "<div style='display:flex;justify-content:space-between;gap:10px;position:relative;'>"
        + "".join(node_html)
        + "</div>"
        + break_html
        + safety_html
        + "</div></div>"
    )
    st.markdown(timeline_html, unsafe_allow_html=True)


def _build_trip_mode_nodes(plan: dict[str, Any]) -> dict[str, Any] | None:
    summary = plan.get("summary", {})
    route_label = str(summary.get("route_overview", "")).strip()
    travel_data = plan.get("travel_options", {}) or {}
    segments = travel_data.get("segments", [])
    if not segments:
        return None

    safety = plan.get("safety_and_help", {}) or {}
    traffic = plan.get("traffic_strategy", {}) or {}
    hospital_strategy = [str(item) for item in safety.get("hospital_strategy", []) if str(item).strip()]
    road_safety = [
        *[str(item) for item in safety.get("vehicle_repair_strategy", []) if str(item).strip()],
        *[str(item) for item in safety.get("avoidance_tips", []) if str(item).strip()],
    ]
    traffic_notes: list[str] = []
    peak_windows = traffic.get("avoid_peak_windows", [])
    if peak_windows:
        traffic_notes.append(f"Avoid peak windows: {', '.join([str(item) for item in peak_windows])}")
    traffic_notes.extend([str(item) for item in traffic.get("if_stuck_then", []) if str(item).strip()])
    car_safety_notes = [*hospital_strategy[:2], *road_safety[:2], *traffic_notes[:2]]

    stay_lookup = _city_stay_lookup(plan)
    selected_days = int(summary.get("selected_trip_days", summary.get("estimated_trip_days", 0)) or 0)
    recommended_days = int(summary.get("recommended_trip_days", summary.get("estimated_trip_days", 0)) or 0)
    fit_message = str(summary.get("day_fit_message", "")).strip()

    car_nodes: list[dict[str, str]] = []
    train_nodes: list[dict[str, str]] = []
    first_city = str(segments[0].get("from_city", "Start")).strip() or "Start"
    trip_fit = (
        f"Selected {selected_days} day(s), suggested {recommended_days} day(s)."
        if selected_days and recommended_days
        else "Trip duration is auto-balanced."
    )
    if fit_message:
        trip_fit = f"{trip_fit} {fit_message}"

    car_nodes.append(
        {
            "title": first_city,
            "subtitle": f"Start around {summary.get('recommended_start_time', '-')}",
            "detail": trip_fit,
        }
    )
    train_nodes.append(
        {
            "title": first_city,
            "subtitle": "Rail option baseline",
            "detail": "Compare comfort and duration across legs.",
        }
    )
    for segment in segments:
        end_city = str(segment.get("to_city", "Stop")).strip() or "Stop"
        road_option = _segment_option_for_mode(segment, "road") or {}
        train_option = _segment_option_for_mode(segment, "train") or {}
        stay_days = stay_lookup.get(_normalize_city(end_city).lower(), 0)
        stay_label = f"Stay {stay_days} day(s)" if stay_days > 0 else "Transit halt"

        road_duration = str(road_option.get("duration_text") or segment.get("road_duration_text") or "-")
        road_pickup = str(road_option.get("pickup_point") or f"Start from {segment.get('from_city', '-')}")
        car_nodes.append(
            {
                "title": end_city,
                "subtitle": f"Car | {road_duration}",
                "detail": f"{stay_label}. {road_pickup}",
            }
        )

        if train_option:
            train_duration = str(train_option.get("duration_text") or "-")
            pickup = str(train_option.get("pickup_point") or f"{segment.get('from_city', '-')}")
            drop = str(train_option.get("drop_point") or f"{end_city}")
            train_detail = f"{pickup} -> {drop}. {stay_label}."
        else:
            train_duration = "No strong rail option"
            train_detail = f"Prefer road for this leg. {stay_label}."
        train_nodes.append(
            {
                "title": end_city,
                "subtitle": f"Train | {train_duration}",
                "detail": train_detail,
            }
        )

    return {
        "route_label": route_label or "Route sequence",
        "car_nodes": car_nodes,
        "train_nodes": train_nodes,
        "car_safety_notes": car_safety_notes,
        "break_markers": summary.get("recommended_breaks", []),
    }


def _render_trip_snapshot(plan: dict[str, Any]) -> None:
    summary = plan.get("summary", {})
    route_label = str(summary.get("route_overview", "")).strip()
    st.subheader("Trip overview")
    st.caption(route_label or "Route sequence")
    with st.container(border=True):
        s1, s2, s3, s4, s5, s6 = st.columns(6)
        s1.metric("Distance", f"{summary.get('distance_km', '-')} km")
        s2.metric("Drive Time", f"{summary.get('road_time_hr', '-')} hr")
        s3.metric("Selected days", summary.get("selected_trip_days", summary.get("estimated_trip_days", "-")))
        s4.metric("Recommended days", summary.get("recommended_trip_days", summary.get("estimated_trip_days", "-")))
        s5.metric("Itinerary days", summary.get("estimated_trip_days", "-"))
        s6.metric("Start by", summary.get("recommended_start_time", "-"))
        st.caption(f"Pace: {str(summary.get('pace', '-')).replace('_', ' ').title()}")
        st.caption(f"Suggested transport: {summary.get('best_transport_mode', '-')}")
        st.caption(f"Avoid driving after: {summary.get('avoid_night_driving_after', '20:00')}")
        st.caption(f"Night driving risk: {summary.get('night_driving_risk', '-')}")
        if summary.get("via_cities"):
            st.caption(f"Via cities: {', '.join(summary.get('via_cities', []))}")
        if summary.get("optimized_via_order_applied"):
            st.caption("Via-city order was optimized for lower travel time.")

        fit_message = str(summary.get("day_fit_message", "")).strip()
        fit_status = str(summary.get("day_fit_status", "")).strip()
        if fit_message:
            if fit_status == "insufficient":
                st.warning(fit_message)
            elif fit_status == "fewer_days_possible":
                st.info(fit_message)
            else:
                st.success(fit_message)


def _render_car_mode_timeline(plan: dict[str, Any]) -> None:
    mode_data = _build_trip_mode_nodes(plan)
    if not mode_data:
        st.caption("Car timeline data is not available for this itinerary.")
        return

    _render_mode_timeline(
        nodes=mode_data["car_nodes"],
        line_color="#0f766e",
        heading="Car timeline (with route breaks)",
        break_markers=mode_data["break_markers"],
        safety_notes=mode_data["car_safety_notes"],
    )


def _render_train_mode_timeline(plan: dict[str, Any]) -> None:
    mode_data = _build_trip_mode_nodes(plan)
    if not mode_data:
        st.caption("Train timeline data is not available for this itinerary.")
        return

    _render_mode_timeline(
        nodes=mode_data["train_nodes"],
        line_color="#2563eb",
        heading="Train timeline",
        break_markers=None,
    )


def _extract_variant_rows(plan: dict[str, Any], key: str, fallback_days: int) -> list[dict[str, Any]]:
    rows = plan.get(key, [])
    if isinstance(rows, list) and rows:
        return rows
    fallback = plan.get("day_plan", [])
    if not isinstance(fallback, list):
        return []
    return fallback[: max(1, fallback_days)] if fallback_days > 0 else fallback


def _render_day_plan_timeline(day_rows: list[dict[str, Any]], heading: str, line_color: str, start_time_label: str) -> None:
    if not day_rows:
        st.caption(f"{heading}: no plan available.")
        return

    clean_start = str(start_time_label).strip() or "-"
    nodes: list[dict[str, str]] = []
    for day in day_rows:
        day_num = int(day.get("day", len(nodes) + 1))
        base_city = str(day.get("base_city", "Stop")).strip() or "Stop"
        highlights = _day_activity_names(day, limit=1)
        top_pick = highlights[0] if highlights else "Local exploration"
        nodes.append(
            {
                "title": f"Day {day_num}",
                "subtitle": f"{base_city} | Start {clean_start}",
                "detail": top_pick,
            }
        )

    _render_mode_timeline(
        nodes=nodes,
        line_color=line_color,
        heading=heading,
        break_markers=None,
    )


def _render_dual_day_plan_timelines(plan: dict[str, Any]) -> None:
    summary = plan.get("summary", {})
    start_label = str(summary.get("recommended_start_time", "-")).strip() or "-"
    user_rows = _extract_variant_rows(
        plan,
        key="user_day_plan",
        fallback_days=int(summary.get("selected_trip_days", 0) or 0),
    )
    recommended_rows = _extract_variant_rows(
        plan,
        key="recommended_day_plan",
        fallback_days=int(summary.get("recommended_trip_days", 0) or 0),
    )
    st.subheader("Day-wise travel timeline")
    _render_day_plan_timeline(user_rows, heading="Requested timeline", line_color="#f97316", start_time_label=start_label)
    _render_day_plan_timeline(
        recommended_rows,
        heading="Recommended timeline",
        line_color="#0ea5e9",
        start_time_label=start_label,
    )


def _render_recommended_day_timeline(plan: dict[str, Any]) -> None:
    summary = plan.get("summary", {})
    start_label = str(summary.get("recommended_start_time", "-")).strip() or "-"
    recommended_rows = _extract_variant_rows(
        plan,
        key="recommended_day_plan",
        fallback_days=int(summary.get("recommended_trip_days", 0) or 0),
    )
    _render_day_plan_timeline(
        recommended_rows,
        heading="Recommended timeline",
        line_color="#0ea5e9",
        start_time_label=start_label,
    )


def _friendly_warning_text(message: str) -> str:
    text = str(message or "").strip()
    lowered = text.lower()
    if "onnx" in lowered or "gemma" in lowered or "llama" in lowered or "llm" in lowered or "planner model" in lowered:
        return "Planning engine fallback was used to keep results fast and available."
    if "timeout" in lowered or "temporarily unavailable" in lowered:
        return "Some live map providers were slow, so partial recommendations are shown."
    return text


def _day_activity_names(day: dict[str, Any], limit: int = 5) -> list[str]:
    values: list[str] = []
    seen = set()
    for section in ("morning", "afternoon", "evening"):
        for item in day.get(section, []):
            text = str(item).strip()
            if not text:
                continue
            key = text.lower()
            if key in seen:
                continue
            seen.add(key)
            values.append(text)
            if len(values) >= limit:
                return values
    return values


def _day_video_topic(day: dict[str, Any], fallback_destination: str) -> str:
    activities = _day_activity_names(day, limit=4)
    for item in activities:
        value = str(item).strip()
        if value and len(value) >= 4:
            return value
    return fallback_destination


def _shift_clock_label(start_label: str, offset_hours: float) -> str:
    text = str(start_label).strip()
    match = re.match(r"^(\d{1,2}):(\d{2})$", text)
    if not match:
        return "-"
    base_h = int(match.group(1))
    base_m = int(match.group(2))
    total_minutes = (base_h * 60) + base_m + int(round(offset_hours * 60))
    total_minutes %= 24 * 60
    out_h = total_minutes // 60
    out_m = total_minutes % 60
    return f"{out_h:02d}:{out_m:02d}"


def _render_day_plans_with_media(
    plan: dict[str, Any],
    interests: list[str],
    month_key: str,
    fallback_destination: str,
) -> None:
    summary = plan.get("summary", {})
    user_rows = _extract_variant_rows(
        plan,
        key="user_day_plan",
        fallback_days=int(summary.get("selected_trip_days", 0) or 0),
    )
    recommended_rows = _extract_variant_rows(
        plan,
        key="recommended_day_plan",
        fallback_days=int(summary.get("recommended_trip_days", 0) or 0),
    )

    if not user_rows and not recommended_rows:
        st.caption("No day plan available.")
        return

    suggested_start = str(summary.get("recommended_start_time", "-")).strip() or "-"

    def _render_day_schedule_timeline(day: dict[str, Any], start_label: str) -> None:
        slots = [
            (_shift_clock_label(start_label, 0.0), "Morning", day.get("morning", []), "#f59e0b"),
            (_shift_clock_label(start_label, 4.0), "Afternoon", day.get("afternoon", []), "#fb7185"),
            (_shift_clock_label(start_label, 8.0), "Evening", day.get("evening", []), "#0ea5e9"),
        ]
        rows: list[str] = []
        for idx, (time_label, label, tasks, color) in enumerate(slots):
            task_items = [str(item).strip() for item in tasks if str(item).strip()]
            task_html = "".join([f"<li>{escape(text)}</li>" for text in task_items[:3]]) or "<li>Explore local highlights</li>"
            connector = "<div style='height:24px;width:2px;background:#cbd5e1;'></div>" if idx < len(slots) - 1 else ""
            rows.append(
                "<div style='display:flex;gap:12px;align-items:flex-start;margin-bottom:4px;'>"
                "<div style='width:74px;text-align:right;padding-top:2px;'>"
                f"<span style='font-size:12px;color:#1f2937;font-weight:700;'>{time_label}</span>"
                "</div>"
                "<div style='display:flex;flex-direction:column;align-items:center;'>"
                f"<div style='width:14px;height:14px;border-radius:50%;background:{color};box-shadow:0 0 0 2px {color};border:2px solid #fff;'></div>"
                f"{connector}"
                "</div>"
                "<div style='flex:1;background:#ffffff;border:1px solid #d1d5db;border-radius:10px;padding:8px 10px;"
                "box-shadow:0 4px 10px rgba(15,23,42,0.06);'>"
                f"<div style='font-weight:700;color:#111827;font-size:13px;'>{label}</div>"
                f"<ul style='margin:6px 0 0 16px;padding:0;color:#374151;font-size:12px;line-height:1.35;'>{task_html}</ul>"
                "</div></div>"
            )
        st.markdown(
            "<div style='padding:8px 6px;'>"
            f"<div style='font-size:12px;color:#374151;margin-bottom:8px;'><b>Suggested day start:</b> {escape(start_label)}</div>"
            + "".join(rows)
            + "</div>",
            unsafe_allow_html=True,
        )

    def _render_variant_plan(day_rows: list[dict[str, Any]], variant_label: str) -> None:
        if not day_rows:
            st.caption(f"{variant_label}: no plan available.")
            return

        day_tabs = st.tabs([f"Day {int(row.get('day', idx + 1))}" for idx, row in enumerate(day_rows)])
        for idx, day in enumerate(day_rows):
            with day_tabs[idx]:
                left, right = st.columns([1.65, 1.0])
                with left:
                    st.markdown(f"**Base city:** {day.get('base_city', '-')}")
                    _render_day_schedule_timeline(day, suggested_start)
                    notes = [str(item).strip() for item in day.get("notes", []) if str(item).strip()]
                    if notes:
                        st.caption("Notes")
                        for item in notes[:3]:
                            st.write(f"- {item}")

                with right:
                    media_city = _normalize_city(str(day.get("base_city", ""))) or fallback_destination
                    topic_hint = _day_video_topic(day, media_city)
                    video_rows, _ = _embedded_video_rows(media_city, interests, topic_hint=topic_hint, limit=1)
                    st.markdown("**Inspiration**")
                    if video_rows:
                        st.video(str(video_rows[0].get("url", "")))
                        st.caption(str(video_rows[0].get("title", "Travel video")))
                    else:
                        st.caption("No embeddable video available for this day.")

                    place_rows = _cached_place_cards(
                        media_city,
                        _join_key(_day_activity_names(day)),
                        month_key=month_key,
                        limit=1,
                    )
                    if place_rows:
                        card = place_rows[0]
                        if card.get("image_url"):
                            st.image(str(card["image_url"]), use_container_width=True)
                        st.caption(f"{card.get('place', media_city)} | Best time: {card.get('best_time', '-')}")

    tabs = st.tabs(["User plan", "Recommended plan"])
    with tabs[0]:
        _render_variant_plan(user_rows, variant_label="User plan")
    with tabs[1]:
        _render_variant_plan(recommended_rows, variant_label="Recommended plan")


def _render_city_recommendations(plan: dict[str, Any], filters: dict[str, Any]) -> None:
    city_rows = plan.get("city_recommendations", [])
    if not city_rows:
        return

    st.subheader("City stops: sightseeing + stay")
    city_tabs = st.tabs([str(item.get("city", "City")) for item in city_rows])
    for idx, item in enumerate(city_rows):
        with city_tabs[idx]:
            left, mid, right = st.columns([0.9, 1.55, 1.55])
            with left:
                halt_label = "Yes" if item.get("recommended_night_halt") else "Optional"
                st.metric("Night halt", halt_label)
                st.metric("Suggested stay", f"{int(item.get('planned_stay_days', item.get('recommended_stay_nights', 0)))} day(s)")
                reason = item.get("reason")
                if reason:
                    st.caption(reason)

            with mid:
                st.markdown("**Sightseeing picks**")
                spots = _pois_to_rows(_curate_items(item.get("tourist_spots", []), limit=CURATED_DISPLAY_LIMIT))
                if spots:
                    st.dataframe(spots, use_container_width=True, hide_index=True)
                else:
                    st.caption("No sightseeing points available.")

            with right:
                st.markdown("**Hotel options**")
                hotels = _pois_to_rows(
                    _curate_hotels(
                        item.get("hotels", []),
                        min_stars=int(filters.get("minimum_hotel_stars", 0)),
                        limit=CURATED_DISPLAY_LIMIT,
                    )
                )
                if hotels:
                    st.dataframe(hotels, use_container_width=True, hide_index=True)
                elif int(filters.get("minimum_hotel_stars", 0)) > 0:
                    st.caption("No hotels matched selected quality filter.")
                else:
                    st.caption("No hotel options available.")


def _render_itinerary_tab(
    plan: dict[str, Any],
    has_pro: bool,
    filters: dict[str, Any],
    destination_for_listings: str | None,
    month_key: str,
    interests: list[str],
) -> None:
    summary = plan.get("summary", {})
    recommendations = plan.get("destination_recommendations", {})
    tourist_spots = _curate_items(recommendations.get("tourist_spots", []), limit=CURATED_DISPLAY_LIMIT)
    stops_for_display = _select_stops_for_display(plan, filters.get("facility_keys", list(FACILITY_LABELS.keys())))
    spot_names = [str(row.get("name", "")) for row in tourist_spots if isinstance(row.get("name"), str)]
    destination_name = destination_for_listings or _route_destination(summary.get("route_overview", ""))
    if has_pro:
        st.caption("Pro active. Results are still curated to top 5 for better readability.")

    sections = st.tabs(["Overview", "Day Plans", "Map", "Services"])

    with sections[0]:
        if summary.get("cache_hit"):
            st.success("Loaded from response cache for faster turnaround.")

        _render_trip_snapshot(plan)
        timeline_tabs = st.tabs(["Recommended timeline", "Car timeline", "Train timeline"])
        with timeline_tabs[0]:
            _render_recommended_day_timeline(plan)
        with timeline_tabs[1]:
            _render_car_mode_timeline(plan)
        with timeline_tabs[2]:
            _render_train_mode_timeline(plan)

        with st.expander("Insights for this route", expanded=False):
            _render_local_knowledge(plan, show_title=False)

        warnings = plan.get("service_warnings", [])
        if warnings:
            st.warning("Some providers timed out. Showing itinerary with available data.")
            shown = set()
            for warning in warnings:
                friendly = _friendly_warning_text(str(warning))
                if friendly in shown:
                    continue
                shown.add(friendly)
                st.caption(f"- {friendly}")

        st.info("Speed mode is already optimized by default.")
        st.divider()
        if tourist_spots:
            best_time_cards = _cached_place_cards(destination_name, _join_key(spot_names), month_key=month_key, limit=1)
            if best_time_cards:
                top = best_time_cards[0]
                st.success(
                    f"Best time suggestion: {top.get('place', destination_name)} is ideal in {top.get('best_time', '-')}. "
                    f"{top.get('trip_month_note', '')}"
                )

    with sections[1]:
        _render_day_plans_with_media(plan, interests=interests, month_key=month_key, fallback_destination=destination_name)

    with sections[2]:
        if filters.get("inline_map", True):
            _render_map_tab(
                plan=plan,
                has_pro=has_pro,
                filters=filters,
                embedded=True,
                show_service_tables=False,
                map_component_key="route_map_inline",
            )
        else:
            st.info("Enable 'Show route map' in filters to display the map.")

    with sections[3]:
        st.subheader("Route services (top 5)")
        _render_route_service_tables(stops_for_display)

        if destination_for_listings:
            st.subheader("Partner listings in destination")
            listings = list_business_listings(destination_for_listings)
            if listings:
                st.dataframe(
                    [
                        {
                            "business": row["business_name"],
                            "type": row["business_type"],
                            "plan": row["price_plan"],
                            "contact": row["contact_info"] if row["is_contact_public"] else "Hidden",
                        }
                        for row in listings
                    ],
                    use_container_width=True,
                    hide_index=True,
                )
            else:
                st.caption("No partner listings yet for this city.")


def _render_map_tab(
    plan: dict[str, Any],
    has_pro: bool,
    filters: dict[str, Any],
    embedded: bool = False,
    show_service_tables: bool = True,
    map_component_key: str = "route_map_component",
) -> None:
    if folium is None or st_folium is None:
        st.error("Map dependencies missing. Install `folium` and `streamlit-folium`.")
        return

    map_data = plan.get("map", {})
    source = map_data.get("source", {})
    destination = map_data.get("destination", {})
    via_points = map_data.get("via_points", [])
    route_polyline = map_data.get("route_polyline", [])
    recommendations = plan.get("destination_recommendations", {})

    stop_sets = _select_stops_for_display(plan, filters.get("facility_keys", list(FACILITY_LABELS.keys())))
    hotel_points = _curate_hotels(
        recommendations.get("hotels", []),
        min_stars=int(filters.get("minimum_hotel_stars", 0)),
        limit=CURATED_DISPLAY_LIMIT,
    )
    if has_pro and not embedded:
        st.caption("Pro active. Route map is kept curated to top 5 overlays for faster rendering.")

    map_obj = folium.Map(location=[20.5937, 78.9629], zoom_start=4, tiles=None, control_scale=True)
    if LOCAL_TILE_URL:
        folium.TileLayer(
            tiles=LOCAL_TILE_URL,
            attr=LOCAL_TILE_ATTR,
            name="Local tiles",
            overlay=False,
            control=True,
        ).add_to(map_obj)
    if not LOCAL_ONLY_MODE:
        folium.TileLayer(
            tiles="https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}",
            attr="Tiles &copy; Esri",
            name="Satellite",
            overlay=False,
            control=True,
        ).add_to(map_obj)
        folium.TileLayer("OpenStreetMap", name="Street", overlay=False, control=True).add_to(map_obj)
    elif not LOCAL_TILE_URL:
        st.caption("Local-only mode is enabled. Set `LOCAL_TILE_URL` to render base tiles from a local tile server.")
    bounds_points: list[tuple[float, float]] = []

    src_lat, src_lon = source.get("lat"), source.get("lon")
    dst_lat, dst_lon = destination.get("lat"), destination.get("lon")

    if isinstance(src_lat, (int, float)) and isinstance(src_lon, (int, float)):
        folium.Marker([src_lat, src_lon], tooltip="Source", icon=folium.Icon(color="green", icon="play")).add_to(map_obj)
        _add_point(bounds_points, src_lat, src_lon)

    if isinstance(dst_lat, (int, float)) and isinstance(dst_lon, (int, float)):
        folium.Marker([dst_lat, dst_lon], tooltip="Destination", icon=folium.Icon(color="red", icon="stop")).add_to(map_obj)
        _add_point(bounds_points, dst_lat, dst_lon)

    for idx, point in enumerate(via_points, start=1):
        via_lat = point.get("lat")
        via_lon = point.get("lon")
        if not isinstance(via_lat, (int, float)) or not isinstance(via_lon, (int, float)):
            continue
        via_name = _clean_name(point.get("name"))
        folium.Marker(
            [via_lat, via_lon],
            tooltip=f"Via {idx}",
            popup=f"Via {idx}: {via_name}",
            icon=folium.Icon(color="blue", icon="flag"),
        ).add_to(map_obj)
        _add_point(bounds_points, via_lat, via_lon)

    if route_polyline:
        folium.PolyLine(route_polyline, color="#1d4ed8", weight=5, opacity=0.75, tooltip="Route").add_to(map_obj)
        step = max(1, len(route_polyline) // 90)
        for lat, lon in route_polyline[::step]:
            _add_point(bounds_points, lat, lon)

    if stop_sets.get("food"):
        _add_poi_layer(
            map_obj,
            POI_LAYER_STYLES["food"]["label"],
            stop_sets.get("food", []),
            POI_LAYER_STYLES["food"]["color"],
            POI_LAYER_STYLES["food"]["prefix"],
            bounds_points,
        )
    if stop_sets.get("hospitals"):
        _add_poi_layer(
            map_obj,
            POI_LAYER_STYLES["hospitals"]["label"],
            stop_sets.get("hospitals", []),
            POI_LAYER_STYLES["hospitals"]["color"],
            POI_LAYER_STYLES["hospitals"]["prefix"],
            bounds_points,
        )
    if stop_sets.get("repair_shops"):
        _add_poi_layer(
            map_obj,
            POI_LAYER_STYLES["repair_shops"]["label"],
            stop_sets.get("repair_shops", []),
            POI_LAYER_STYLES["repair_shops"]["color"],
            POI_LAYER_STYLES["repair_shops"]["prefix"],
            bounds_points,
        )
    if stop_sets.get("fuel_stations"):
        _add_poi_layer(
            map_obj,
            POI_LAYER_STYLES["fuel_stations"]["label"],
            stop_sets.get("fuel_stations", []),
            POI_LAYER_STYLES["fuel_stations"]["color"],
            POI_LAYER_STYLES["fuel_stations"]["prefix"],
            bounds_points,
        )
    if hotel_points:
        _add_poi_layer(
            map_obj,
            POI_LAYER_STYLES["hotels"]["label"],
            hotel_points,
            POI_LAYER_STYLES["hotels"]["color"],
            POI_LAYER_STYLES["hotels"]["prefix"],
            bounds_points,
        )

    folium.LayerControl(collapsed=False).add_to(map_obj)
    map_obj.get_root().html.add_child(folium.Element(_map_legend_html()))
    _fit_route_bounds(map_obj, bounds_points)
    map_height = 460 if embedded else 620
    st_folium(map_obj, width=None, height=map_height, key=_next_map_component_key(map_component_key))

    if show_service_tables:
        st.markdown("**Route services list**")
        _render_route_service_tables(stop_sets)


def _render_inspiration_tab(
    plan: dict[str, Any],
    destination: str | None,
    interests: list[str],
    month_key: str,
) -> None:
    city_rows: list[dict[str, Any]] = []
    seen = set()

    for row in plan.get("city_recommendations", []) or []:
        city_name = _normalize_city(str(row.get("city", "")))
        if not city_name:
            continue
        key = city_name.lower()
        if key in seen:
            continue
        seen.add(key)
        city_rows.append(
            {
                "city": city_name,
                "tourist_spots": row.get("tourist_spots", []),
            }
        )

    destination_name = destination or _route_destination(plan.get("summary", {}).get("route_overview", ""))
    if not city_rows and destination_name:
        city_rows.append(
            {
                "city": destination_name,
                "tourist_spots": (plan.get("destination_recommendations", {}) or {}).get("tourist_spots", []),
            }
        )

    if not city_rows:
        st.info("Generate a trip first to see city-wise inspiration.")
        return

    st.subheader("City-wise inspiration")
    city_tabs = st.tabs([row["city"] for row in city_rows])
    for idx, city_row in enumerate(city_rows):
        with city_tabs[idx]:
            city_name = city_row["city"]
            spot_names = []
            for row in city_row.get("tourist_spots", []):
                name = row.get("name")
                if isinstance(name, str) and name.strip():
                    spot_names.append(name.strip())

            st.markdown("**Video guides (embed only)**")
            topic_hint = " ".join([name for name in spot_names[:2] if name.strip()])
            video_rows, video_note = _embedded_video_rows(city_name, interests, topic_hint=topic_hint, limit=3)
            st.caption(video_note)
            if video_rows:
                video_cols = st.columns(2)
                for video_idx, row in enumerate(video_rows):
                    with video_cols[video_idx % 2]:
                        with st.container(border=True):
                            st.markdown(f"**{row.get('title', 'Travel video')}**")
                            channel = row.get("channel", "")
                            published = row.get("published_at", "")
                            subtitle = channel if not published else f"{channel} | {published[:10]}"
                            st.caption(subtitle)
                            st.video(str(row.get("url", "")))
            else:
                st.caption("No embeddable videos are available for this city right now.")

            st.markdown("**Visual highlights**")
            cards = _cached_place_cards(city_name, _join_key(spot_names), month_key=month_key, limit=4)
            if not cards:
                st.caption("No visual cards available for this city.")
                continue

            card_cols = st.columns(2)
            for card_idx, card in enumerate(cards):
                with card_cols[card_idx % 2]:
                    with st.container(border=True):
                        if card.get("image_url"):
                            st.image(card["image_url"], use_container_width=True)
                        else:
                            st.info("Image not available")
                        st.markdown(f"**{card['place']}**")
                        st.caption(f"Best time: {card['best_time']}")
                        st.caption(card["trip_month_note"])
                        if card.get("best_time_reason"):
                            st.write(card["best_time_reason"])
                        if card.get("description"):
                            st.write(card["description"][:190] + ("..." if len(card["description"]) > 190 else ""))
                        source_url = str(card.get("source_url", "")).strip()
                        if source_url:
                            st.link_button("Learn more", source_url, use_container_width=True)


def _render_feedback_tab(user_id: int) -> None:
    st.subheader("Feedback rewards")
    current_tokens = get_wallet_tokens(user_id)
    st.metric("Your token balance", current_tokens)

    with st.form("feedback_form"):
        trip_ref = st.text_input("Trip reference (optional)", placeholder="e.g., DEL-JAI-2026-01")
        place_name = st.text_input("Location/service used", placeholder="e.g., ABC Dhaba")
        category = st.selectbox("Category", ["restaurant", "hotel", "hospital", "repair_shop", "tourist_spot", "transport"])
        rating = st.slider("Overall rating", min_value=1, max_value=5, value=4)
        q1 = st.radio("Was this place/service clean and safe?", ["Yes", "Partly", "No"], horizontal=True)
        q2 = st.radio("Was price fair?", ["Yes", "Average", "No"], horizontal=True)
        q3 = st.radio("Would you recommend it to others?", ["Yes", "Maybe", "No"], horizontal=True)
        submitted = st.form_submit_button("Submit feedback and earn tokens")

    if not submitted:
        return

    if not place_name.strip():
        st.error("Please provide a place/service name.")
        return

    positive = sum(1 for value in [q1, q2, q3] if value in ["Yes", "Maybe", "Partly", "Average"])
    tokens_awarded = 3 + positive + (1 if rating >= 4 else 0)

    save_feedback(
        user_id=user_id,
        trip_ref=trip_ref.strip(),
        place_name=place_name.strip(),
        category=category,
        rating=rating,
        answers={"safety": q1, "price": q2, "recommend": q3},
        tokens_awarded=tokens_awarded,
    )
    new_balance = add_tokens(user_id, tokens_awarded)
    st.success(f"Feedback saved. You earned {tokens_awarded} tokens. New balance: {new_balance}")


def _render_reviewer_tab(user_id: int, user: dict[str, Any]) -> None:
    st.subheader("Become a public reviewer")
    st.caption("If you make your profile public, travelers can contact you directly.")

    with st.form("reviewer_profile"):
        display_name = st.text_input("Display name", value=user.get("full_name", ""))
        bio = st.text_area("Short bio", placeholder="e.g., Frequent road-tripper across South India")
        contact_info = st.text_input("Contact (email/phone/social)", placeholder="Optional")
        is_public = st.checkbox("Allow travelers to contact me")
        submitted = st.form_submit_button("Save reviewer profile")

    if submitted:
        upsert_reviewer_profile(
            user_id=user_id,
            display_name=display_name.strip() or user.get("full_name", "Reviewer"),
            bio=bio.strip(),
            contact_info=contact_info.strip(),
            is_public=is_public,
        )
        st.success("Reviewer profile updated.")

    st.divider()
    st.write("**Public reviewers**")

    reviewers = list_public_reviewers()
    if not reviewers:
        st.caption("No public reviewers yet.")
        return

    for reviewer in reviewers:
        st.markdown(f"**{reviewer['display_name']}**")
        if reviewer.get("bio"):
            st.caption(reviewer["bio"])
        st.write(f"Contact: {reviewer.get('contact_info') or 'Not shared'}")

        button_key = f"connect_{reviewer['display_name']}"
        if st.button(f"I connected with {reviewer['display_name']} (reward self +1 token)", key=button_key):
            new_balance = add_tokens(user_id, 1)
            st.success(f"Connection recorded. Your balance is now {new_balance} tokens.")


def render() -> None:
    apply_global_theme()
    st.title("TaraRumPum Travel Planner")
    _apply_pending_history_prefill()
    st.session_state[MAP_RENDER_COUNTER_KEY] = 0

    user = require_logged_in_user()
    user_id = int(user["id"])
    with st.sidebar:
        st.markdown("### Planner Control Center")
        render_logged_in_caption(user)
        render_logout_button()

    preferences = _render_main_preferences(user_id, in_sidebar=True)
    _render_route_input_and_generate(user_id, preferences, in_sidebar=True)
    st.caption("Use the sidebar to configure route, preferences, and generation. Main area stays results-focused.")

    plan = st.session_state.get("latest_plan")
    destination_for_listings = st.session_state.get("latest_destination")

    filters = {
        "minimum_hotel_stars": 0,
        "facility_keys": list(FACILITY_LABELS.keys()),
        "inline_map": True,
    }
    if plan:
        filters = _render_result_filters(in_sidebar=True)

    tab_labels = ["Itinerary", "Inspiration", "Feedback + Tokens", "Reviewer Connect"]
    tabs = st.tabs(tab_labels)

    with tabs[0]:
        if not plan:
            st.info("Generate a trip first.")
        else:
            _render_itinerary_tab(
                plan,
                preferences["has_pro"],
                filters,
                destination_for_listings,
                preferences["month_key"],
                preferences["interests"],
            )

    with tabs[1]:
        if not plan:
            st.info("Generate a trip first.")
        else:
            _render_inspiration_tab(
                plan=plan,
                destination=destination_for_listings,
                interests=preferences["interests"],
                month_key=preferences["month_key"],
            )

    with tabs[2]:
        _render_feedback_tab(user_id)

    with tabs[3]:
        _render_reviewer_tab(user_id, user)
