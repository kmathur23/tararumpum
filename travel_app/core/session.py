from typing import Any

import streamlit as st

AUTH_SESSION_KEY = "auth"


def ensure_auth_state() -> None:
    if AUTH_SESSION_KEY not in st.session_state:
        st.session_state[AUTH_SESSION_KEY] = {"is_logged_in": False, "user": None}


def get_auth_state() -> dict[str, Any]:
    ensure_auth_state()
    return st.session_state[AUTH_SESSION_KEY]


def set_auth_state(is_logged_in: bool, user: dict[str, Any] | None = None) -> None:
    st.session_state[AUTH_SESSION_KEY] = {"is_logged_in": is_logged_in, "user": user}


def require_login(redirect_page: str = "pages/1_Register.py") -> dict[str, Any]:
    auth = get_auth_state()
    if not auth.get("is_logged_in"):
        st.warning("Please register/login first.")
        st.switch_page(redirect_page)
    return auth
