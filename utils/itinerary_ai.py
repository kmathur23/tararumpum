import os
import json
from openai import OpenAI

def _get_client():
    # Streamlit secrets or env var
    api_key = os.getenv("OPENAI_API_KEY")
    if not api_key:
        # Streamlit injects secrets as env vars in many deploys, but not always.
        # We'll raise a clear error for the UI to display.
        raise RuntimeError("OPENAI_API_KEY is not set. Add it to .streamlit/secrets.toml or env vars.")
    return OpenAI(api_key=api_key)

def generate_itinerary(payload: dict) -> dict:
    """
    Returns a structured itinerary JSON:
    {
      "summary": {...},
      "day_plan": [...],
      "stops_between": [...],
      "food_recommendations": [...],
      "safety_and_help": {...},
      "traffic_strategy": {...}
    }
    """
    client = _get_client()

    # Keep the model instruction strongly structured so UI rendering is easy.
    system = (
        "You are an expert India travel planner. "
        "Return ONLY valid JSON (no markdown, no backticks). "
        "Be practical and safety-aware. Avoid hallucinating exact addresses/phone numbers. "
        "If you mention a place, provide the area/locality level only, not precise claims."
    )

    schema_hint = {
        "summary": {
            "route_overview": "string",
            "pace": "relaxed|balanced|cover_all",
            "best_start_time_suggestion": "string",
            "estimated_trip_days": "number"
        },
        "day_plan": [
            {
                "day": 1,
                "base_city": "string",
                "morning": ["string"],
                "afternoon": ["string"],
                "evening": ["string"],
                "notes": ["string"]
            }
        ],
        "stops_between": [
            {
                "segment": "string",
                "suggested_stop_type": "refreshment|viewpoint|fuel|restroom",
                "why": "string",
                "timing_tip": "string"
            }
        ],
        "food_recommendations": [
            {
                "city_or_area": "string",
                "must_try": ["string"],
                "diet_notes": ["string"]
            }
        ],
        "safety_and_help": {
            "hospital_strategy": ["string"],
            "vehicle_repair_strategy": ["string"],
            "avoidance_tips": ["string"]
        },
        "traffic_strategy": {
            "avoid_peak_windows": ["string"],
            "if_stuck_then": ["string"]
        }
    }

    user = {
        "task": "Create an itinerary within India from source to destination.",
        "user_inputs": payload,
        "required_json_shape_example": schema_hint
    }

    # Responses API (recommended for new projects)
    resp = client.responses.create(
        model="gpt-5",
        input=[
            {"role": "system", "content": system},
            {"role": "user", "content": json.dumps(user, ensure_ascii=False)}
        ],
    )

    text = resp.output_text.strip()
    return json.loads(text)

