import json
import requests

OLLAMA_URL = "http://localhost:11434/api/generate"
MODEL = "gemma3:270m"

def generate_itinerary(payload: dict) -> dict:
    system = (
        "You are an expert India travel planner. "
        "Return ONLY valid JSON. No markdown. "
        "Do not invent exact addresses/phone numbers; keep location at area/locality level."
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

    prompt = json.dumps(
        {
            "system": system,
            "task": "Create an itinerary within India from source to destination.",
            "user_inputs": payload,
            "required_json_shape_example": schema_hint,
        },
        ensure_ascii=False,
    )

    r = requests.post(
        OLLAMA_URL,
        json={
            "model": MODEL,
            "prompt": prompt,
            "stream": False,
            "options": {"temperature": 0.4}
        },
        timeout=120,
    )
    r.raise_for_status()
    text = r.json()["response"].strip()

    # Some models occasionally add leading text; try to recover JSON safely
    start = text.find("{")
    end = text.rfind("}")
    if start == -1 or end == -1 or end <= start:
        raise ValueError("Model did not return JSON.")
    return json.loads(text[start:end+1])
