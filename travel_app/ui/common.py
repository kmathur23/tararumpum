import streamlit as st

from travel_app import config
from travel_app.core.session import require_login, set_auth_state


def require_logged_in_user() -> dict:
    auth = require_login(redirect_page=config.LOGIN_PAGE)
    return auth["user"]


def render_logged_in_caption(user: dict) -> None:
    st.caption(f"Logged in as: {user['full_name']} ({user['email']})")


def render_logout_button() -> None:
    if st.button("Logout", use_container_width=True):
        set_auth_state(False, None)
        # Navigation pages are dynamic; rerun so Account pages are rebuilt first.
        st.rerun()
