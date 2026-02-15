import os

import streamlit as st


def apply_global_theme() -> None:
    local_only_mode = os.getenv("LOCAL_ONLY_MODE", "0") == "1"
    font_import = (
        ""
        if local_only_mode
        else "@import url('https://fonts.googleapis.com/css2?family=Sora:wght@400;600;700;800&family=Manrope:wght@400;500;600;700&display=swap');"
    )
    css = """
        <style>
        __FONT_IMPORT__

        :root {
            --trp-bg-a: #f6f8ef;
            --trp-bg-b: #dcefe2;
            --trp-bg-c: #f4ece1;
            --trp-text: #1f2a22;
            --trp-muted: #4e6458;
            --trp-accent: #0f766e;
            --trp-accent-soft: #d6f2ec;
            --trp-warm: #e7823a;
            --trp-border: #cddfd4;
            --trp-card: rgba(255, 255, 255, 0.72);
            --trp-shadow: 0 12px 28px rgba(26, 63, 47, 0.12);
        }

        .stApp {
            background:
                radial-gradient(1200px 450px at 7% -10%, rgba(15, 118, 110, 0.18), transparent 70%),
                radial-gradient(900px 380px at 98% 0%, rgba(231, 130, 58, 0.17), transparent 65%),
                linear-gradient(145deg, var(--trp-bg-a), var(--trp-bg-b) 54%, var(--trp-bg-c));
            color: var(--trp-text);
        }

        html, body, [class*="css"] {
            font-family: "Manrope", "Avenir Next", "Segoe UI", sans-serif;
        }

        h1, h2, h3 {
            font-family: "Sora", "Trebuchet MS", sans-serif;
            letter-spacing: -0.01em;
            color: #14211b;
        }

        .block-container {
            max-width: 1180px;
            padding-top: 1.2rem;
            padding-bottom: 1.5rem;
        }

        @keyframes trp-rise {
            from { opacity: 0; transform: translateY(10px); }
            to { opacity: 1; transform: translateY(0); }
        }

        div[data-testid="stForm"],
        div[data-testid="stMetric"],
        div[data-testid="stDataFrame"],
        div[data-testid="stAlert"] {
            animation: trp-rise 280ms ease-out;
        }

        div[data-testid="stSidebar"] {
            background: linear-gradient(180deg, rgba(246, 250, 246, 0.9), rgba(225, 240, 234, 0.92));
            border-right: 1px solid var(--trp-border);
        }

        div[data-testid="stForm"],
        div[data-testid="stMetric"] {
            background: var(--trp-card);
            border: 1px solid var(--trp-border);
            border-radius: 18px;
            box-shadow: var(--trp-shadow);
            backdrop-filter: blur(6px);
        }

        div[data-testid="stMetric"] {
            padding: 0.55rem 0.8rem;
        }

        .trp-hero {
            background: linear-gradient(125deg, rgba(15, 118, 110, 0.96), rgba(24, 148, 130, 0.95) 55%, rgba(231, 130, 58, 0.86));
            border: 1px solid rgba(255, 255, 255, 0.23);
            border-radius: 22px;
            padding: 1.15rem 1.25rem;
            margin-bottom: 1rem;
            color: #f8fffd;
            box-shadow: 0 14px 30px rgba(15, 77, 69, 0.26);
            animation: trp-rise 280ms ease-out;
        }

        .trp-hero h1,
        .trp-hero h2,
        .trp-hero h3,
        .trp-hero p {
            margin: 0;
            color: #f8fffd;
        }

        .trp-chip {
            display: inline-block;
            font-size: 0.75rem;
            font-weight: 700;
            letter-spacing: 0.06em;
            text-transform: uppercase;
            background: rgba(255, 255, 255, 0.18);
            border: 1px solid rgba(255, 255, 255, 0.36);
            border-radius: 999px;
            padding: 0.2rem 0.56rem;
            margin-bottom: 0.45rem;
        }

        .trp-panel {
            background: var(--trp-card);
            border: 1px solid var(--trp-border);
            border-radius: 18px;
            padding: 0.95rem 1rem;
            box-shadow: var(--trp-shadow);
            margin-bottom: 0.75rem;
        }

        .trp-panel h4 {
            margin: 0 0 0.35rem;
            font-family: "Sora", "Trebuchet MS", sans-serif;
            color: #1b2e25;
            font-size: 1rem;
        }

        .trp-panel p,
        .trp-panel li {
            color: var(--trp-muted);
            margin: 0.2rem 0;
            font-size: 0.93rem;
            line-height: 1.45;
        }

        .trp-panel ul {
            margin: 0;
            padding-left: 1.05rem;
        }

        .trp-step-grid {
            display: grid;
            grid-template-columns: repeat(3, minmax(0, 1fr));
            gap: 0.7rem;
            margin-bottom: 0.85rem;
        }

        .trp-step-card {
            background: var(--trp-card);
            border: 1px solid var(--trp-border);
            border-radius: 14px;
            padding: 0.72rem 0.78rem;
            box-shadow: var(--trp-shadow);
            min-height: 88px;
        }

        .trp-step-card b {
            display: block;
            color: #153328;
            margin-bottom: 0.28rem;
        }

        .trp-step-card span {
            color: var(--trp-muted);
            font-size: 0.88rem;
        }

        div[data-testid="stButton"] button[kind="primary"] {
            background: linear-gradient(95deg, var(--trp-accent), #0f9a8e);
            color: #f5fffd;
            border: 1px solid rgba(12, 88, 81, 0.35);
            border-radius: 11px;
            font-weight: 700;
            letter-spacing: 0.01em;
        }

        div[data-testid="stButton"] button {
            border-radius: 11px;
        }

        [data-testid="stTabs"] [data-baseweb="tab-list"] {
            gap: 0.35rem;
            background: rgba(255, 255, 255, 0.56);
            border: 1px solid var(--trp-border);
            border-radius: 12px;
            padding: 0.18rem;
        }

        [data-testid="stTabs"] [data-baseweb="tab"] {
            border-radius: 10px;
            color: #2d4a3e;
            font-weight: 600;
            padding: 0.45rem 0.7rem;
        }

        [data-testid="stTabs"] [aria-selected="true"] {
            background: var(--trp-accent-soft);
            color: #0e5a53;
        }

        [data-testid="stTabs"] [data-baseweb="tab-panel"] {
            margin-top: 0.75rem;
            padding: 0.9rem 0.95rem;
            border: 1px solid var(--trp-border);
            border-radius: 14px;
            background: rgba(255, 255, 255, 0.52);
            box-shadow: var(--trp-shadow);
        }

        @media (max-width: 960px) {
            .trp-step-grid {
                grid-template-columns: 1fr;
            }

            .block-container {
                padding-top: 0.85rem;
            }

            .trp-hero {
                border-radius: 16px;
                padding: 1rem 0.95rem;
            }
        }
        </style>
        """
    css = css.replace("__FONT_IMPORT__", font_import)
    st.markdown(
        css,
        unsafe_allow_html=True,
    )


def render_hero(title: str, subtitle: str, chip: str | None = None) -> None:
    chip_html = f'<div class="trp-chip">{chip}</div>' if chip else ""
    st.markdown(
        f"""
        <div class="trp-hero">
            {chip_html}
            <h2>{title}</h2>
            <p>{subtitle}</p>
        </div>
        """,
        unsafe_allow_html=True,
    )


def render_info_panel(title: str, body_html: str) -> None:
    st.markdown(
        f"""
        <div class="trp-panel">
            <h4>{title}</h4>
            {body_html}
        </div>
        """,
        unsafe_allow_html=True,
    )


def render_step_cards(cards: list[tuple[str, str]]) -> None:
    chunks = []
    for heading, body in cards:
        chunks.append(f'<div class="trp-step-card"><b>{heading}</b><span>{body}</span></div>')

    st.markdown(f'<div class="trp-step-grid">{"".join(chunks)}</div>', unsafe_allow_html=True)
