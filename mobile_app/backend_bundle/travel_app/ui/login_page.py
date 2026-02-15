import streamlit as st

from travel_app import config
from travel_app.core.auth import verify_login
from travel_app.core.session import get_auth_state, set_auth_state
from travel_app.ui.theme import apply_global_theme, render_hero, render_info_panel


def render() -> None:
    apply_global_theme()
    auth = get_auth_state()
    if auth.get("is_logged_in"):
        st.info("You are already logged in.")
        if st.button("Go to Itinerary Builder", use_container_width=True):
            st.switch_page(config.ITINERARY_PAGE)
        return

    render_hero(
        title="Welcome Back, Explorer",
        subtitle="Log in to build smart route-aware itineraries with live maps, rewards, and trip feedback.",
        chip="Traveler Login",
    )

    left, right = st.columns([1.05, 0.95], gap="large")
    with left:
        render_info_panel(
            "Why sign in?",
            (
                "<ul>"
                "<li>Save trip plans and access monthly Pro controls.</li>"
                "<li>Earn reward tokens when you submit travel feedback.</li>"
                "<li>View route-level overlays for food, hospitals, and repair stops.</li>"
                "</ul>"
            ),
        )
        render_info_panel(
            "Quick Tip",
            "<p>Use the same account across months to keep your wallet and reviewer history in one place.</p>",
        )

    with right:
        with st.form("login_form", clear_on_submit=False):
            st.subheader("Sign in")
            email = st.text_input("Email", key="login_email")
            password = st.text_input("Password", type="password", key="login_pass")
            submitted = st.form_submit_button("Login", type="primary", use_container_width=True)

        if submitted:
            ok, message, user = verify_login(email, password)
            if not ok:
                st.error(message)
            else:
                set_auth_state(True, user)
                st.success(message)
                st.switch_page(config.ITINERARY_PAGE)

        st.caption("Not registered yet?")
        if st.button("Create an account", use_container_width=True):
            st.switch_page(config.REGISTER_PAGE)
