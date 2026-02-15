from __future__ import annotations

import hashlib
import json
import os
import time
from typing import Any

import requests

OLLAMA_URL = os.getenv("OLLAMA_URL", "http://localhost:11434/api/generate")
OLLAMA_MODEL = os.getenv("OLLAMA_MODEL", "llama3.2:1b")
OLLAMA_TIMEOUT_SEC = int(os.getenv("OLLAMA_TIMEOUT_SEC", "40"))
OLLAMA_TEMPERATURE = float(os.getenv("OLLAMA_TEMPERATURE", "0.3"))
OLLAMA_KEEP_ALIVE = os.getenv("OLLAMA_KEEP_ALIVE", "20m")
OLLAMA_MAX_TOKENS = int(os.getenv("OLLAMA_MAX_TOKENS", "220"))
OLLAMA_NUM_CTX = int(os.getenv("OLLAMA_NUM_CTX", "1536"))
OLLAMA_NUM_BATCH = int(os.getenv("OLLAMA_NUM_BATCH", "0"))
OLLAMA_NUM_THREAD = int(os.getenv("OLLAMA_NUM_THREAD", "0"))
OLLAMA_NUM_GPU = int(os.getenv("OLLAMA_NUM_GPU", "-2"))
LLM_RESPONSE_CACHE_TTL_SEC = int(os.getenv("LLM_RESPONSE_CACHE_TTL_SEC", "900"))
ENABLE_LLM_RESPONSE_CACHE = os.getenv("ENABLE_LLM_RESPONSE_CACHE", "1") != "0"
ENABLE_KV_CONTEXT_CACHE = os.getenv("ENABLE_KV_CONTEXT_CACHE", "1") != "0"

try:
    import onnxruntime_genai as og  # type: ignore
except Exception:
    og = None

ONNX_MODEL_DIR = os.getenv("ONNX_MODEL_DIR", "").strip()
_PLAN_CACHE: dict[str, tuple[float, list[dict[str, Any]]]] = {}
_KV_CONTEXT_CACHE: dict[str, list[int]] = {}
_ONNX_RUNTIME: tuple[Any, Any] | None = None
_OLLAMA_SESSION = requests.Session()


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


def _cache_key(
    payload: dict[str, Any],
    destination: str,
    days: int,
    pace: str,
    tourist_pois: list[dict[str, Any]],
    model_name: str,
    rag_context: str,
    draft_day_plan: list[dict[str, Any]] | None,
    max_tokens: int,
    temperature: float,
) -> str:
    spot_names = [str(row.get("name", "")).strip() for row in tourist_pois[:25]]
    data = {
        "source": payload.get("source"),
        "destination": destination,
        "days": days,
        "pace": pace,
        "interests": payload.get("interests", []),
        "budget_tier": payload.get("budget_tier"),
        "with_kids": payload.get("with_kids", False),
        "senior_citizens": payload.get("senior_citizens", False),
        "model_name": model_name,
        "spot_names": spot_names,
        "rag_context": rag_context[:2200],
        "draft": draft_day_plan or [],
        "max_tokens": max_tokens,
        "temperature": temperature,
    }
    return hashlib.sha256(json.dumps(data, sort_keys=True, default=str).encode("utf-8")).hexdigest()


def _cache_get(key: str) -> list[dict[str, Any]] | None:
    if not ENABLE_LLM_RESPONSE_CACHE:
        return None
    row = _PLAN_CACHE.get(key)
    if not row:
        return None
    ts, value = row
    if (time.time() - ts) > LLM_RESPONSE_CACHE_TTL_SEC:
        _PLAN_CACHE.pop(key, None)
        return None
    return json.loads(json.dumps(value))


def _cache_set(key: str, value: list[dict[str, Any]]) -> None:
    if not ENABLE_LLM_RESPONSE_CACHE:
        return
    _PLAN_CACHE[key] = (time.time(), json.loads(json.dumps(value)))


def _ollama_options(selected_temperature: float, selected_max_tokens: int) -> dict[str, Any]:
    options: dict[str, Any] = {
        "temperature": selected_temperature,
        "num_predict": selected_max_tokens,
    }
    if OLLAMA_NUM_CTX > 0:
        options["num_ctx"] = OLLAMA_NUM_CTX
    if OLLAMA_NUM_BATCH > 0:
        options["num_batch"] = OLLAMA_NUM_BATCH
    if OLLAMA_NUM_THREAD > 0:
        options["num_thread"] = OLLAMA_NUM_THREAD
    # Keep Ollama defaults unless explicitly configured.
    if OLLAMA_NUM_GPU >= 0:
        options["num_gpu"] = OLLAMA_NUM_GPU
    return options


def _get_onnx_runtime() -> tuple[Any, Any]:
    global _ONNX_RUNTIME
    if og is None:
        raise RuntimeError("onnxruntime_genai is not installed.")
    if not ONNX_MODEL_DIR:
        raise RuntimeError("ONNX_MODEL_DIR is not configured.")
    if _ONNX_RUNTIME is None:
        model = og.Model(ONNX_MODEL_DIR)
        tokenizer = og.Tokenizer(model)
        _ONNX_RUNTIME = (model, tokenizer)
    return _ONNX_RUNTIME


def _generate_with_onnx(prompt_data: dict[str, Any], max_tokens: int, temperature: float) -> str:
    model, tokenizer = _get_onnx_runtime()
    params = og.GeneratorParams(model)
    try:
        params.set_search_options(max_new_tokens=max_tokens, temperature=temperature)
    except Exception:
        params.set_search_options(max_length=max_tokens, temperature=temperature)
    input_ids = tokenizer.encode(json.dumps(prompt_data, ensure_ascii=False))
    params.input_ids = input_ids
    generator = og.Generator(model, params)
    while not generator.is_done():
        generator.compute_logits()
        generator.generate_next_token()
    output_tokens = generator.get_sequence(0)
    if len(output_tokens) > len(input_ids):
        output_tokens = output_tokens[len(input_ids) :]
    return str(tokenizer.decode(output_tokens))


def generate_day_plan_with_gemma(
    payload: dict[str, Any],
    destination: str,
    days: int,
    pace: str,
    tourist_pois: list[dict[str, Any]],
    rag_context: str | None = None,
    draft_day_plan: list[dict[str, Any]] | None = None,
    model_name: str | None = None,
    timeout_sec: int | None = None,
    kv_cache_key: str | None = None,
    max_tokens: int | None = None,
    temperature: float | None = None,
    use_onnx_runtime: bool = False,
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
            "india_knowledge_context": (rag_context or "")[:2200],
            "draft_day_plan": draft_day_plan or [],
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
    selected_temperature = float(temperature if temperature is not None else OLLAMA_TEMPERATURE)
    selected_max_tokens = int(max_tokens or OLLAMA_MAX_TOKENS)

    key = _cache_key(
        payload=payload,
        destination=destination,
        days=days,
        pace=pace,
        tourist_pois=tourist_pois,
        model_name=selected_model,
        rag_context=rag_context or "",
        draft_day_plan=draft_day_plan,
        max_tokens=selected_max_tokens,
        temperature=selected_temperature,
    )
    cached = _cache_get(key)
    if cached is not None:
        return cached

    if use_onnx_runtime:
        text_response = _generate_with_onnx(prompt_data, max_tokens=selected_max_tokens, temperature=selected_temperature)
        parsed = _extract_json_block(text_response)
    else:
        request_payload: dict[str, Any] = {
            "model": selected_model,
            "prompt": json.dumps(prompt_data, ensure_ascii=False),
            "stream": False,
            "keep_alive": OLLAMA_KEEP_ALIVE,
            "options": _ollama_options(selected_temperature, selected_max_tokens),
        }
        if ENABLE_KV_CONTEXT_CACHE and kv_cache_key and kv_cache_key in _KV_CONTEXT_CACHE:
            request_payload["context"] = _KV_CONTEXT_CACHE[kv_cache_key]

        response = _OLLAMA_SESSION.post(
            OLLAMA_URL,
            json=request_payload,
            timeout=selected_timeout,
        )
        response.raise_for_status()
        body = response.json()
        if ENABLE_KV_CONTEXT_CACHE and kv_cache_key:
            context_tokens = body.get("context")
            if isinstance(context_tokens, list):
                _KV_CONTEXT_CACHE[kv_cache_key] = context_tokens
        parsed = _extract_json_block(str(body.get("response", "")))
    raw_day_plan = parsed.get("day_plan", [])
    if not isinstance(raw_day_plan, list):
        raise ValueError("Gemma response missing day_plan list.")

    normalized: list[dict[str, Any]] = []
    for index in range(days):
        raw_day = raw_day_plan[index] if index < len(raw_day_plan) and isinstance(raw_day_plan[index], dict) else {}
        normalized.append(_normalize_day(index + 1, destination, raw_day))

    _cache_set(key, normalized)
    return normalized
