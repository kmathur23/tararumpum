import streamlit as st

from travel_app import config
from travel_app.core.session import ensure_auth_state, get_auth_state


def run_navigation() -> None:
    st.set_page_config(page_title=config.APP_TITLE, page_icon=config.APP_ICON, layout=config.APP_LAYOUT)
    ensure_auth_state()
    auth = get_auth_state()

    pages = {
        "Plan Your Trip": [
            st.Page(config.ITINERARY_PAGE, title="AI Itinerary Builder", icon="🗺️"),
        ],
        "Business": [
            st.Page(config.BUSINESS_PAGE, title="Owner Listing Portal", icon="🏪"),
        ],
    }
    if not auth.get("is_logged_in"):
        pages["Account"] = [
            st.Page(config.LOGIN_PAGE, title="Login", icon="🔐"),
            st.Page(config.REGISTER_PAGE, title="Register", icon="👤"),
        ]

    st.navigation(pages).run()
