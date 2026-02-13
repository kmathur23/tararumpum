import streamlit as st

from travel_app import config
from travel_app.core.auth import register_user, verify_login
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
        title="Create Your Travel Profile",
        subtitle="Register once to unlock itinerary planning, route map overlays, monthly Pro, and feedback rewards.",
        chip="New Traveler",
    )

    left, right = st.columns([1.05, 0.95], gap="large")
    with left:
        render_info_panel(
            "What you get",
            (
                "<ul>"
                "<li>AI-assisted day plans aligned to your pace.</li>"
                "<li>Route overlays for food stops, hospitals, and repair shops.</li>"
                "<li>Reward wallet for reviews and community contributions.</li>"
                "</ul>"
            ),
        )
        render_info_panel(
            "Account setup",
            "<p>Use a valid email and an 8+ character password. You will be auto-logged in after registration.</p>",
        )

    with right:
        with st.form("register_form", clear_on_submit=False):
            st.subheader("Create account")
            full_name = st.text_input("Full name", key="reg_name")
            email = st.text_input("Email", key="reg_email")
            password = st.text_input("Password", type="password", key="reg_pass")
            submitted = st.form_submit_button("Create account", type="primary", use_container_width=True)

        if submitted:
            ok, message = register_user(full_name, email, password)
            if not ok:
                st.error(message)
            else:
                st.success(message)
                ok_login, _, user = verify_login(email, password)
                if ok_login and user:
                    set_auth_state(True, user)
                    st.success("Account created. Redirecting to itinerary builder...")
                    st.switch_page(config.ITINERARY_PAGE)

        st.caption("Already have an account?")
        if st.button("Go to login", use_container_width=True):
            st.switch_page(config.LOGIN_PAGE)
