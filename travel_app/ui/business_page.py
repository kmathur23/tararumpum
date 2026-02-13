import streamlit as st

from travel_app.core.db import save_business_listing
from travel_app.ui.common import render_logged_in_caption, render_logout_button, require_logged_in_user


def render() -> None:
    user = require_logged_in_user()
    st.title("Business Portal")
    render_logged_in_caption(user)
    st.caption("For restaurant/hotel/repair owners who want visibility in traveler itineraries.")

    with st.form("business_listing"):
        owner_name = st.text_input("Owner name")
        business_name = st.text_input("Business name")
        business_type = st.selectbox("Business type", ["restaurant", "hotel", "repair_shop", "pharmacy", "fuel_station"])
        city = st.text_input("City", placeholder="e.g., Jaipur")
        contact_info = st.text_input("Contact details", placeholder="Phone/email")
        is_contact_public = st.checkbox("Show contact details to users")
        plan = st.radio(
            "Listing plan",
            ["basic", "priority"],
            index=0,
            help="Priority plan gets higher placement in itinerary recommendations for matching cities.",
        )
        submitted = st.form_submit_button("Submit listing")

    if submitted:
        if not owner_name.strip() or not business_name.strip() or not city.strip():
            st.error("Owner name, business name, and city are required.")
        else:
            save_business_listing(
                owner_name=owner_name.strip(),
                business_name=business_name.strip(),
                business_type=business_type,
                city=city.strip(),
                contact_info=contact_info.strip(),
                is_contact_public=is_contact_public,
                price_plan=plan,
            )
            st.success("Listing submitted. Your request is now in review queue.")

    st.info("Payment and verification workflow can be added on top of this listing pipeline.")
    render_logout_button()
