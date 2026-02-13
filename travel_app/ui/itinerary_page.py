from __future__ import annotations

from datetime import date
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

    rows = []
    for item in pois:
        tags = item.get("tags", {}) or {}
        rows.append(
            {
                "name": _clean_name(item.get("name")),
                "type": _poi_category(tags),
                "area": _poi_area(tags),
                "timing": _timing(tags),
                "highlights": _highlights(tags),
            }
        )
    return rows


def _limit_for_plan(items: list[Any], has_pro_plan: bool, free_limit: int) -> list[Any]:
    return items if has_pro_plan else items[:free_limit]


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
                use_gemma_planner = st.checkbox(
                    "Use Gemma 3 270M planner",
                    value=True,
                    help="Uses local Ollama model `gemma3:270m` for day-wise activity planning.",
                )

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
        "use_gemma_planner": use_gemma_planner,
        "month_key": month_key,
        "has_pro": pro_enabled,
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
                    st.session_state["route_source"] = item.get("source", "")
                    st.session_state["route_destination"] = item.get("destination", "")
                    st.session_state["pref_days"] = int(item.get("days") or prefs["days"])
                    if item.get("start_date"):
                        try:
                            st.session_state["pref_start_day"] = date.fromisoformat(str(item["start_date"]))
                        except Exception:
                            pass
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
                "enable_local_llm": prefs["use_gemma_planner"],
                "extra_notes": notes,
                "country": "India",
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


def _render_itinerary_tab(
    plan: dict[str, Any],
    has_pro: bool,
    destination_for_listings: str | None,
    month_key: str,
) -> None:
    summary = plan.get("summary", {})

    st.subheader("Trip snapshot")
    m1, m2, m3, m4 = st.columns(4)
    m1.metric("Distance", f"{summary.get('distance_km', '-')} km")
    m2.metric("Drive Time", f"{summary.get('road_time_hr', '-')} hr")
    m3.metric("Trip Days", summary.get("estimated_trip_days", "-"))
    m4.metric("Pace", str(summary.get("pace", "-")).replace("_", " ").title())
    st.caption(f"Suggested transport: {summary.get('best_transport_mode', '-')}")
    if summary.get("planner_model"):
        st.caption(f"Planner model: {summary.get('planner_model')}")

    warnings = plan.get("service_warnings", [])
    if warnings:
        st.warning("Some providers timed out. Showing itinerary with available data.")
        for warning in warnings:
            st.caption(f"- {warning}")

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

    recommendations = plan.get("destination_recommendations", {})
    spots = _pois_to_rows(recommendations.get("tourist_spots", []))
    hotels = _pois_to_rows(recommendations.get("hotels", []))
    spot_names = [str(row.get("name", "")) for row in recommendations.get("tourist_spots", []) if isinstance(row.get("name"), str)]

    st.subheader("Destination recommendations")
    r1, r2 = st.columns(2)
    with r1:
        st.markdown("**Tourist spots**")
        if spots:
            st.dataframe(_limit_for_plan(spots, has_pro, 10), use_container_width=True, hide_index=True)
        else:
            st.caption("No tourist spot data available.")

    with r2:
        st.markdown("**Hotels**")
        if hotels:
            st.dataframe(_limit_for_plan(hotels, has_pro, 10), use_container_width=True, hide_index=True)
        else:
            st.caption("No hotel data available.")

    st.markdown("**Visual highlights**")
    destination_name = destination_for_listings or (summary.get("route_overview", "").split(" to ")[-1] or "")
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

    st.subheader("En-route support")
    stops = plan.get("stops_between", {})
    food_rows = _pois_to_rows(stops.get("food", []))
    hospital_rows = _pois_to_rows(stops.get("hospitals", []))
    repair_rows = _pois_to_rows(stops.get("repair_shops", []))

    if not has_pro:
        st.info("Free tier shows top 5 rows per category. Monthly Pro unlocks complete lists.")

    tab_food, tab_hospitals, tab_repairs = st.tabs(["Restaurants", "Hospitals", "Repair Shops"])
    with tab_food:
        st.dataframe(_limit_for_plan(food_rows, has_pro, 5), use_container_width=True, hide_index=True)
    with tab_hospitals:
        st.dataframe(_limit_for_plan(hospital_rows, has_pro, 5), use_container_width=True, hide_index=True)
    with tab_repairs:
        st.dataframe(_limit_for_plan(repair_rows, has_pro, 5), use_container_width=True, hide_index=True)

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


def _render_map_tab(plan: dict[str, Any], has_pro: bool) -> None:
    if folium is None or st_folium is None:
        st.error("Map dependencies missing. Install `folium` and `streamlit-folium`.")
        return

    map_data = plan.get("map", {})
    source = map_data.get("source", {})
    destination = map_data.get("destination", {})
    route_polyline = map_data.get("route_polyline", [])
    stops = plan.get("stops_between", {})
    recommendations = plan.get("destination_recommendations", {})

    food_points = _limit_for_plan(stops.get("food", []), has_pro, 8)
    hospital_points = _limit_for_plan(stops.get("hospitals", []), has_pro, 8)
    repair_points = _limit_for_plan(stops.get("repair_shops", []), has_pro, 8)
    hotel_points = _limit_for_plan(recommendations.get("hotels", []), has_pro, 8)

    if not has_pro:
        st.info("Free map mode: route + top 8 markers/category. Monthly Pro unlocks full overlays.")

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

    if route_polyline:
        folium.PolyLine(route_polyline, color="#1d4ed8", weight=5, opacity=0.75, tooltip="Route").add_to(map_obj)
        step = max(1, len(route_polyline) // 90)
        for lat, lon in route_polyline[::step]:
            _add_point(bounds_points, lat, lon)

    _add_poi_layer(map_obj, "Restaurants", food_points, "orange", "Restaurant", bounds_points)
    _add_poi_layer(map_obj, "Hospitals", hospital_points, "red", "Hospital", bounds_points)
    _add_poi_layer(map_obj, "Repair Shops", repair_points, "purple", "Repair", bounds_points)
    _add_poi_layer(map_obj, "Hotels", hotel_points, "cadetblue", "Hotel", bounds_points)

    folium.LayerControl(collapsed=False).add_to(map_obj)
    _fit_route_bounds(map_obj, bounds_points)
    st_folium(map_obj, width=None, height=620)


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

    destination_name = destination or (plan.get("summary", {}).get("route_overview", "").split(" to ")[-1] or "")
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
                    if embed_videos and row.get("source") == "youtube_api":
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

    tab_itinerary, tab_map, tab_inspiration, tab_feedback, tab_reviewer = st.tabs(
        ["Itinerary", "Route Map", "Inspiration", "Feedback + Tokens", "Reviewer Connect"]
    )

    with tab_itinerary:
        if not plan:
            st.info("Generate a trip first.")
        else:
            _render_itinerary_tab(
                plan,
                preferences["has_pro"],
                destination_for_listings,
                preferences["month_key"],
            )

    with tab_map:
        if not plan:
            st.info("Generate a trip first.")
        else:
            _render_map_tab(plan, preferences["has_pro"])

    with tab_inspiration:
        if not plan:
            st.info("Generate a trip first.")
        else:
            _render_inspiration_tab(
                plan=plan,
                destination=destination_for_listings,
                interests=preferences["interests"],
                month_key=preferences["month_key"],
            )

    with tab_feedback:
        _render_feedback_tab(user_id)

    with tab_reviewer:
        _render_reviewer_tab(user_id, user)
