#!/usr/bin/env python3
from __future__ import annotations

import argparse
import json
from pathlib import Path


SYSTEM_PROMPT = (
    "You are a grounding selector for itinerary narration. "
    "Select only allowed stop_name values and allowed fact_id values."
)


def _load_json(path: Path) -> dict:
    with path.open("r", encoding="utf-8") as handle:
        return json.load(handle)


def _build_prompt(itinerary: dict) -> tuple[str, str] | None:
    day_plans = itinerary.get("day_plans") or []
    grounding = itinerary.get("grounding") or {}
    stop_facts = grounding.get("stop_facts") or {}

    allowed_stops: list[tuple[int, str]] = []
    fact_options: list[str] = []
    facts_by_stop: dict[tuple[int, str], list[str]] = {}
    fact_text: dict[str, str] = {}

    for day in day_plans:
        day_index = int(day.get("day_index", 0))
        for stop in day.get("stops") or []:
            if stop.get("category") == "travel":
                continue
            name = str(stop.get("name") or "").strip()
            if not name:
                continue
            key = f"d{day_index}:{' '.join(name.lower().split())}"
            fact_rows = stop_facts.get(key) or []
            if not fact_rows:
                continue
            allowed_stops.append((day_index, name))
            ids: list[str] = []
            for row in fact_rows:
                fact_id = str(row.get("fact_id") or "").strip()
                text = str(row.get("text") or "").strip()
                if not fact_id or not text:
                    continue
                ids.append(fact_id)
                fact_text[fact_id] = text
            if ids:
                facts_by_stop[(day_index, name)] = ids

    if not allowed_stops:
        return None

    for day, stop_name in allowed_stops:
        ids = ",".join(facts_by_stop.get((day, stop_name), []))
        fact_options.append(f"* day={day}, stop={stop_name}, fact_ids={ids}")
    for fact_id, text in sorted(fact_text.items()):
        fact_options.append(f"* {fact_id}: {text}")

    prompt = (
        "Output strict JSON only:\n"
        '{"notes":[{"day":1,"stop_name":"...","fact_id":"S001"}]}\n\n'
        "ALLOWED_STOPS:\n"
        + "\n".join(f"- day={day}, stop={name}" for day, name in allowed_stops)
        + "\n\nFACT_OPTIONS:\n"
        + "\n".join(fact_options)
    )

    # Deterministic target: first available fact per day stop.
    seen_days: set[int] = set()
    notes = []
    for day, stop_name in allowed_stops:
        if day in seen_days:
            continue
        ids = facts_by_stop.get((day, stop_name), [])
        if not ids:
            continue
        notes.append({"day": day, "stop_name": stop_name, "fact_id": ids[0]})
        seen_days.add(day)
    if not notes:
        return None

    completion = json.dumps({"notes": notes}, ensure_ascii=True)
    return prompt, completion


def main() -> int:
    parser = argparse.ArgumentParser(description="Build LoRA SFT dataset from itinerary JSON exports.")
    parser.add_argument("--plans-dir", type=Path, required=True, help="Directory with exported trip JSON files.")
    parser.add_argument("--output-file", type=Path, required=True, help="Output jsonl file path.")
    parser.add_argument("--max-samples", type=int, default=0, help="Optional max sample cap.")
    args = parser.parse_args()

    files = sorted(args.plans_dir.rglob("*.json"))
    if not files:
        raise SystemExit(f"No JSON files found under: {args.plans_dir}")

    args.output_file.parent.mkdir(parents=True, exist_ok=True)
    written = 0
    with args.output_file.open("w", encoding="utf-8") as out:
        for path in files:
            payload = _load_json(path)
            itinerary = payload.get("itinerary") if isinstance(payload, dict) else None
            if not isinstance(itinerary, dict):
                continue
            sample = _build_prompt(itinerary)
            if not sample:
                continue
            prompt, completion = sample
            row = {
                "messages": [
                    {"role": "system", "content": SYSTEM_PROMPT},
                    {"role": "user", "content": prompt},
                    {"role": "assistant", "content": completion},
                ]
            }
            out.write(json.dumps(row, ensure_ascii=True) + "\n")
            written += 1
            if args.max_samples > 0 and written >= args.max_samples:
                break

    print(f"Wrote {written} samples to {args.output_file}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
