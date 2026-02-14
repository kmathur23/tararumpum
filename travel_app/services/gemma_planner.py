from __future__ import annotations

import json
import os
from typing import Any

import requests

OLLAMA_URL = os.getenv("OLLAMA_URL", "http://localhost:11434/api/generate")
OLLAMA_MODEL = os.getenv("OLLAMA_MODEL", "gemma3:12b")
OLLAMA_TIMEOUT_SEC = int(os.getenv("OLLAMA_TIMEOUT_SEC", "55"))
OLLAMA_TEMPERATURE = float(os.getenv("OLLAMA_TEMPERATURE", "0.3"))


def _extract_json_block(text: str) -> dict[str, Any]:
    raw = text.strip()
    start = raw.find("{")
    end = raw.rfind("}")
    if start == -1 or end == -1 or end <= start:
        raise ValueError("Gemma did not return valid JSON.")
    return json.loads(raw[start : end + 1])


def _is_meaningful_item(value: str | None) -> bool:
    if not value:
        return False
    normalized = value.strip().lower()
    if not normalized:
        return False
    return normalized not in {"unnamed", "unnamed place", "none", "-", "na", "n/a", "unknown"}


def _sanitize_list(items: Any, fallback_prefix: str) -> list[str]:
    out: list[str] = []
    if isinstance(items, list):
        for item in items:
            if isinstance(item, str) and _is_meaningful_item(item):
                out.append(item.strip())
    if out:
        return out
    return [fallback_prefix]


def _normalize_day(day_num: int, destination: str, raw: dict[str, Any]) -> dict[str, Any]:
    return {
        "day": day_num,
        "base_city": raw.get("base_city") or destination,
        "morning": _sanitize_list(raw.get("morning"), f"Explore {destination} old town"),
        "afternoon": _sanitize_list(raw.get("afternoon"), f"Local lunch and landmark visit in {destination}"),
        "evening": _sanitize_list(raw.get("evening"), f"Sunset and dinner in {destination}"),
        "notes": _sanitize_list(raw.get("notes"), "Keep buffer time for traffic and rest"),
    }


def generate_day_plan_with_gemma(
    payload: dict[str, Any],
    destination: str,
    days: int,
    pace: str,
    tourist_pois: list[dict[str, Any]],
    model_name: str | None = None,
    timeout_sec: int | None = None,
) -> list[dict[str, Any]]:
    spot_names: list[str] = []
    for row in tourist_pois:
        name = row.get("name")
        if isinstance(name, str) and _is_meaningful_item(name):
            spot_names.append(name.strip())
        if len(spot_names) >= 25:
            break

    prompt_data = {
        "system": (
            "You are an India travel planner. Return ONLY valid JSON. "
            "No markdown. Do not include unnamed places. Keep activities practical."
        ),
        "task": "Generate a day-wise itinerary.",
        "input": {
            "source": payload.get("source"),
            "destination": destination,
            "days": days,
            "pace": pace,
            "interests": payload.get("interests", []),
            "budget_tier": payload.get("budget_tier", "Mid-range"),
            "with_kids": payload.get("with_kids", False),
            "senior_citizens": payload.get("senior_citizens", False),
            "candidate_spots": spot_names,
        },
        "output_schema": {
            "day_plan": [
                {
                    "day": 1,
                    "base_city": destination,
                    "morning": ["Activity 1"],
                    "afternoon": ["Activity 2"],
                    "evening": ["Activity 3"],
                    "notes": ["Tip"],
                }
            ]
        },
    }

    selected_model = model_name or OLLAMA_MODEL
    selected_timeout = int(timeout_sec or OLLAMA_TIMEOUT_SEC)

    response = requests.post(
        OLLAMA_URL,
        json={
            "model": selected_model,
            "prompt": json.dumps(prompt_data, ensure_ascii=False),
            "stream": False,
            "options": {"temperature": OLLAMA_TEMPERATURE},
        },
        timeout=selected_timeout,
    )
    response.raise_for_status()

    body = response.json()
    parsed = _extract_json_block(str(body.get("response", "")))
    raw_day_plan = parsed.get("day_plan", [])
    if not isinstance(raw_day_plan, list):
        raise ValueError("Gemma response missing day_plan list.")

    normalized: list[dict[str, Any]] = []
    for index in range(days):
        raw_day = raw_day_plan[index] if index < len(raw_day_plan) and isinstance(raw_day_plan[index], dict) else {}
        normalized.append(_normalize_day(index + 1, destination, raw_day))

    return normalized
