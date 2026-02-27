from __future__ import annotations


def stop_key(day_index: int, stop_name: str) -> str:
    normalized = " ".join((stop_name or "").strip().split()).lower()
    return f"d{day_index}:{normalized}"
