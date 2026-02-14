from __future__ import annotations

from datetime import date
import re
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
from travel_app.ui.theme import apply_global_theme, render_hero, render_info_panel

try:
    import folium
    from folium.plugins import MarkerCluster
    from streamlit_folium import st_folium
except Exception:
    folium = None
    MarkerCluster = None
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
    marker_container = MarkerCluster(name=layer_name) if MarkerCluster is not None else feature_group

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
            radius=5,
            color=color,
            fill=True,
            fill_opacity=0.8,
            popup=popup,
            tooltip=f"{prefix}: {_clean_name(point.get('name'))}",
        ).add_to(marker_container)

        _add_point(all_bounds_points, lat, lon)

    if MarkerCluster is not None:
        marker_container.add_to(feature_group)
    feature_group.add_to(map_obj)


def _render_main_preferences(user_id: int) -> dict[str, Any]:
    st.subheader("Trip setup")
    with st.container(border=True):
        primary_a, primary_b, primary_c, primary_d = st.columns([1.25, 1.1, 0.9, 1.0])
        with primary_a:
            pace = st.selectbox("Trip style", ["Relaxed", "Balanced", "Cover all tourist spots"], index=1)
        with primary_b:
            start_day = st.date_input("Start date", value=date.today(), key="pref_start_day")
        with primary_c:
            days = st.slider("Days", 1, 14, 5, key="pref_days")
        with primary_d:
            travel_mode = st.selectbox("Transport", ["Auto", "Car", "Bike", "Train", "Bus", "Flight + Local"], index=0)

        with st.expander("Advanced options", expanded=False):
            row1, row2 = st.columns(2)
            with row1:
                budget_tier = st.selectbox("Hotel budget", ["Budget", "Mid-range", "Premium"], index=1)
                interests = st.multiselect(
                    "Interests",
                    ["Heritage", "Nature", "Food", "Shopping", "Spiritual", "Adventure", "Museums", "Beaches", "Nightlife"],
                    default=["Food", "Heritage"],
                )
            with row2:
                dietary = st.multiselect(
                    "Dietary preference",
                    ["Veg", "Non-veg", "Jain", "Vegan", "No preference"],
                    default=["No preference"],
                )
                with_kids = st.checkbox("Traveling with kids?")
                senior_citizens = st.checkbox("Traveling with senior citizens?")
                quick_mode = st.checkbox(
                    "Quick response mode",
                    value=True,
                    help="Faster itinerary generation using parallel data fetch and compact result limits.",
                )
                use_gemma_planner = st.checkbox(
                    "Use AI day planner (Gemma)",
                    value=True,
                    help="Uses local Ollama model for day-wise activity planning.",
                )
                llm_choice_label = st.selectbox(
                    "AI planner model",
                    ["Auto (Recommended)", "Gemma 3 1B (Fast)", "Gemma 3 12B (Quality)"],
                    index=2,
                    disabled=not use_gemma_planner,
                )

                if llm_choice_label == "Gemma 3 1B (Fast)":
                    llm_model_pref = "gemma3:1b"
                elif llm_choice_label == "Gemma 3 12B (Quality)":
                    llm_model_pref = "gemma3:12b"
                else:
                    llm_model_pref = "auto"

        month_key = start_day.strftime("%Y-%m")
        pro_enabled = has_pro_for_month(user_id, month_key)
        pill1, pill2, pill3 = st.columns([0.35, 0.4, 0.25])
        with pill1:
            st.caption(f"Month: `{month_key}`")
        with pill2:
            st.caption("Plan: Pro active" if pro_enabled else "Plan: Free")
        with pill3:
            if not pro_enabled and st.button("Activate Pro", use_container_width=True):
                activate_monthly_pro(user_id, month_key)
                st.success(f"Pro enabled for {month_key}.")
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
        "month_key": month_key,
        "has_pro": pro_enabled,
    }


def _render_result_filters() -> dict[str, Any]:
    st.subheader("Results filters")
    with st.container(border=True):
        col1, col2, col3 = st.columns([1.0, 1.9, 0.8])
        with col1:
            hotel_choice = st.selectbox(
                "Hotel quality",
                ["Any", "3+ star", "4+ star", "5 star"],
                index=0,
                key="flt_hotel_quality",
            )
        with col2:
            selected_overlays = st.multiselect(
                "Map/list overlays",
                options=list(FACILITY_LABELS.values()),
                default=list(FACILITY_LABELS.values()),
                key="flt_facility_overlays",
            )
        with col3:
            inline_map = st.toggle("Show route map", value=True, key="flt_inline_map")

        st.caption("Display mode is curated for clarity: top 5 options per section.")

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


def _render_route_input_and_generate(user_id: int, prefs: dict[str, Any]) -> None:
    recent = list_recent_searches(user_id, limit=3)
    if recent:
        st.caption("Recent searches")
        history_cols = st.columns(len(recent))
        for idx, item in enumerate(recent):
            label = f"{item.get('source')} -> {item.get('destination')}"
            if len(label) > 28:
                label = label[:27] + "…"
            with history_cols[idx]:
                if st.button(label, key=f"recent_{idx}", use_container_width=True):
                    st.session_state[PENDING_HISTORY_PREFILL_KEY] = {
                        "source": item.get("source", ""),
                        "destination": item.get("destination", ""),
                        "days": item.get("days") or prefs["days"],
                        "start_date": str(item.get("start_date") or ""),
                    }
                    st.rerun()

    st.subheader("Plan your route")
    with st.container(border=True):
        c1, c2 = st.columns(2)
        with c1:
            source = st.text_input("Source city", placeholder="e.g., Bengaluru", key="route_source")
        with c2:
            destination = st.text_input("Destination city", placeholder="e.g., Mysuru", key="route_destination")

        notes = st.text_area(
            "Special preferences",
            placeholder="Family-friendly stops, avoid late-night travel, specific cuisines, etc.",
            key="route_notes",
        )
        st.markdown("**Multi-city route (optional)**")
        via_input_col, days_col, add_col, remove_col, clear_col = st.columns([1.45, 0.65, 0.65, 0.65, 0.6])
        with via_input_col:
            st.text_input(
                "Add intermediate city",
                placeholder="e.g., Ramanagara",
                key="route_add_city_name",
                label_visibility="collapsed",
            )
        with days_col:
            st.number_input(
                "Days",
                min_value=0,
                max_value=14,
                value=int(st.session_state.get("route_add_city_days", 1) or 1),
                step=1,
                key="route_add_city_days",
                help="Set days to spend in this city (0 = transit halt).",
            )
        with add_col:
            if st.button("Add city", key="route_add_city_btn", use_container_width=True):
                _add_via_city(source, destination)
        with remove_col:
            if st.button("Undo last", key="route_undo_city_btn", use_container_width=True):
                _remove_last_via_city()
        with clear_col:
            if st.button("Clear", key="route_clear_city_btn", use_container_width=True):
                _clear_via_cities()

        via_stops = [
            row
            for row in _get_via_stops()
            if _city_key(row.get("city", "")) not in {_city_key(source), _city_key(destination)}
        ]
        via_cities = [row["city"] for row in via_stops]
        if via_stops:
            stop_tokens = [f"{row['city']} ({int(row.get('days', 1))} day)" for row in via_stops]
            st.caption(f"Intermediate cities: {' -> '.join(stop_tokens)}")
        else:
            st.caption("No intermediate cities selected.")
        st.caption(f"You can add up to {MAX_VIA_CITIES} intermediate cities.")

        route_preview = " -> ".join([part for part in [source, *via_cities, destination] if _normalize_city(part)])
        if route_preview:
            st.caption(f"Route preview: {route_preview}")

        route_options_a, route_options_b = st.columns(2)
        with route_options_a:
            optimize_waypoints = st.checkbox(
                "Auto-optimize via-city order for faster route",
                value=True,
                key="route_optimize_waypoints",
            )
        with route_options_b:
            avoid_night_driving = st.checkbox(
                "Avoid night driving",
                value=True,
                key="route_avoid_night",
            )

        if st.button("Generate itinerary", type="primary", use_container_width=True):
            if not source or not destination:
                st.error("Please enter both source and destination.")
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
                "extra_notes": notes,
                "country": "India",
                "via_cities": via_cities,
                "via_city_stays": via_stops,
                "optimize_waypoints": optimize_waypoints,
                "avoid_night_driving": avoid_night_driving,
            }

            with st.status("Preparing trip request...", expanded=True) as status:
                status.write("Collecting route and preference inputs...")
                try:
                    status.update(label="Generating itinerary...", state="running")
                    itinerary = generate_itinerary(payload)
                    status.write("Saving history and finalizing output...")
                    st.session_state["latest_plan"] = itinerary
                    st.session_state["latest_destination"] = destination
                    save_search_history(
                        user_id=user_id,
                        source=source,
                        destination=destination,
                        start_date=str(prefs["start_day"]),
                        days=int(prefs["days"]),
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
) -> None:
    summary = plan.get("summary", {})
    recommendations = plan.get("destination_recommendations", {})
    tourist_spots = _curate_items(recommendations.get("tourist_spots", []), limit=CURATED_DISPLAY_LIMIT)
    stops_for_display = _select_stops_for_display(plan, filters.get("facility_keys", list(FACILITY_LABELS.keys())))
    spot_names = [str(row.get("name", "")) for row in tourist_spots if isinstance(row.get("name"), str)]
    if has_pro:
        st.caption("Pro active. Results are still curated to top 5 for better readability.")

    st.subheader("Trip snapshot")
    m1, m2, m3, m4, m5, m6 = st.columns(6)
    m1.metric("Distance", f"{summary.get('distance_km', '-')} km")
    m2.metric("Drive Time", f"{summary.get('road_time_hr', '-')} hr")
    m3.metric("Selected days", summary.get("selected_trip_days", summary.get("estimated_trip_days", "-")))
    m4.metric("Recommended days", summary.get("recommended_trip_days", summary.get("estimated_trip_days", "-")))
    m5.metric("Itinerary days", summary.get("estimated_trip_days", "-"))
    m6.metric("Start by", summary.get("recommended_start_time", "-"))
    st.caption(f"Pace: {str(summary.get('pace', '-')).replace('_', ' ').title()}")
    st.caption(f"Suggested transport: {summary.get('best_transport_mode', '-')}")
    if summary.get("planner_model"):
        st.caption(f"Planner model: {summary.get('planner_model')}")
    if summary.get("via_cities"):
        st.caption(f"Via cities used: {', '.join(summary.get('via_cities', []))}")
    if summary.get("optimized_via_order_applied"):
        st.caption("Via-city order was optimized for shorter travel time.")

    fit_message = str(summary.get("day_fit_message", "")).strip()
    fit_status = str(summary.get("day_fit_status", "")).strip()
    if fit_message:
        if fit_status == "insufficient":
            st.warning(fit_message)
        elif fit_status == "fewer_days_possible":
            st.info(fit_message)
        else:
            st.success(fit_message)

    with st.container(border=True):
        g1, g2, g3 = st.columns(3)
        g1.metric("Avoid driving after", summary.get("avoid_night_driving_after", "20:00"))
        g2.metric("Night driving risk", summary.get("night_driving_risk", "-"))
        g3.metric("Curated results", f"Top {CURATED_DISPLAY_LIMIT}")
        break_rows = summary.get("recommended_breaks", [])
        if break_rows:
            st.write("Recommended breaks:")
            for item in break_rows[:CURATED_DISPLAY_LIMIT]:
                label = "Meal break" if item.get("type") == "meal_break" else "Short break"
                st.caption(
                    f"- {label} around {item.get('break_time')} "
                    f"for ~{item.get('break_minutes')} min after ~{item.get('after_drive_hours')} hr drive."
                )

    warnings = plan.get("service_warnings", [])
    if warnings:
        st.warning("Some providers timed out. Showing itinerary with available data.")
        for warning in warnings:
            st.caption(f"- {warning}")

    _render_transport_sections(plan)
    st.divider()
    _render_city_recommendations(plan, filters)

    if filters.get("inline_map", True):
        st.subheader("Route map with service overlays")
        _render_map_tab(
            plan=plan,
            has_pro=has_pro,
            filters=filters,
            embedded=True,
            show_service_tables=False,
            map_component_key="route_map_inline",
        )

    st.subheader("Day-by-day plan")
    for day in plan.get("day_plan", []):
        with st.expander(f"Day {day.get('day')} - {day.get('base_city', '')}", expanded=False):
            c1, c2, c3 = st.columns(3)
            with c1:
                st.markdown("**Morning**")
                for item in day.get("morning", []):
                    st.write(f"- {item}")
            with c2:
                st.markdown("**Afternoon**")
                for item in day.get("afternoon", []):
                    st.write(f"- {item}")
            with c3:
                st.markdown("**Evening**")
                for item in day.get("evening", []):
                    st.write(f"- {item}")

    st.markdown("**Visual highlights**")
    destination_name = destination_for_listings or _route_destination(summary.get("route_overview", ""))
    visual_cards = build_place_cards(destination_name, spot_names, month_key=month_key, limit=3)
    if visual_cards:
        cols = st.columns(3)
        for idx, card in enumerate(visual_cards):
            with cols[idx % 3]:
                with st.container(border=True):
                    if card.get("image_url"):
                        st.image(card["image_url"], use_container_width=True)
                    st.caption(card["place"])
                    st.caption(f"Best time: {card['best_time']}")
                    if card.get("trip_month_note"):
                        st.caption(card["trip_month_note"])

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
    folium.TileLayer(
        tiles="https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}",
        attr="Tiles &copy; Esri",
        name="Satellite",
        overlay=False,
        control=True,
    ).add_to(map_obj)
    folium.TileLayer("OpenStreetMap", name="Street", overlay=False, control=True).add_to(map_obj)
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
        _add_poi_layer(map_obj, "Restaurants", stop_sets.get("food", []), "orange", "Restaurant", bounds_points)
    if stop_sets.get("hospitals"):
        _add_poi_layer(map_obj, "Hospitals", stop_sets.get("hospitals", []), "red", "Hospital", bounds_points)
    if stop_sets.get("repair_shops"):
        _add_poi_layer(map_obj, "Repair Shops", stop_sets.get("repair_shops", []), "purple", "Repair", bounds_points)
    if stop_sets.get("fuel_stations"):
        _add_poi_layer(map_obj, "Fuel Stations", stop_sets.get("fuel_stations", []), "darkblue", "Fuel", bounds_points)
    if hotel_points:
        _add_poi_layer(map_obj, "Hotels", hotel_points, "cadetblue", "Hotel", bounds_points)

    folium.LayerControl(collapsed=False).add_to(map_obj)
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
    recommendations = plan.get("destination_recommendations", {})
    spot_names = []
    for row in recommendations.get("tourist_spots", []):
        name = row.get("name")
        if isinstance(name, str):
            spot_names.append(name)

    destination_name = destination or _route_destination(plan.get("summary", {}).get("route_overview", ""))
    if not destination_name:
        st.info("Generate a trip first to see videos and visual place cards.")
        return

    st.subheader("Video guides")
    video_rows, video_note = build_video_cards(destination_name, interests, limit=4)
    st.caption(video_note)
    embed_videos = st.toggle("Embed videos", value=True, help="Play available YouTube videos directly inside the app.")

    if not video_rows:
        st.caption("No video suggestions available at the moment.")
    else:
        cols = st.columns(2)
        for idx, row in enumerate(video_rows):
            with cols[idx % 2]:
                with st.container(border=True):
                    if row.get("thumbnail"):
                        st.image(row["thumbnail"], use_container_width=True)
                    st.markdown(f"**{row.get('title', 'Travel video')}**")
                    channel = row.get("channel", "")
                    published = row.get("published_at", "")
                    subtitle = channel if not published else f"{channel} | {published[:10]}"
                    st.caption(subtitle)
                    if embed_videos and row.get("source") in {"youtube_api", "youtube_web"}:
                        st.video(row["url"])
                    else:
                        button_label = "Open YouTube search" if row.get("source") == "youtube_search" else "Watch on YouTube"
                        st.link_button(button_label, row["url"], use_container_width=True)

    st.subheader("Place visuals and best time")
    cards = build_place_cards(destination_name, spot_names, month_key=month_key, limit=4)
    if not cards:
        st.caption("No place cards available.")
        return

    cols = st.columns(3)
    for idx, card in enumerate(cards):
        with cols[idx % 3]:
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
                st.link_button("Learn more", card["source_url"], use_container_width=True)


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
    st.title("AI Travel Itinerary Planner")
    _apply_pending_history_prefill()
    st.session_state[MAP_RENDER_COUNTER_KEY] = 0

    user = require_logged_in_user()
    user_id = int(user["id"])
    identity, action = st.columns([0.76, 0.24])
    with identity:
        render_logged_in_caption(user)
    with action:
        render_logout_button()

    render_hero(
        title="Design Smarter India Trips",
        subtitle="Compact planner, route overlays, videos, and visual place guidance in one workspace.",
        chip="Planner Workspace",
    )
    render_info_panel(
        "Quick flow",
        "<p>Set preferences, enter route, generate itinerary, then explore map and inspiration tabs.</p>",
    )

    preferences = _render_main_preferences(user_id)
    _render_route_input_and_generate(user_id, preferences)

    plan = st.session_state.get("latest_plan")
    destination_for_listings = st.session_state.get("latest_destination")

    filters = {
        "minimum_hotel_stars": 0,
        "facility_keys": list(FACILITY_LABELS.keys()),
        "inline_map": True,
    }
    if plan:
        filters = _render_result_filters()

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
