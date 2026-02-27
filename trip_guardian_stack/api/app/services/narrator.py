from __future__ import annotations

import asyncio
import json
import re

import httpx

from app.core.config import get_settings
from app.schemas.itinerary import GroundingPack, ItineraryPlan, Poi
from app.services.rag.utils import stop_key


def _fallback_narration(plan: ItineraryPlan) -> str:
    fragments = []
    for day in plan.day_plans:
        picked = False
        for stop in day.stops:
            if stop.category == "travel":
                continue
            key = stop_key(day.day_index, stop.name)
            facts = plan.grounding.stop_facts.get(key, []) if plan.grounding else []
            if facts:
                fragments.append(f"Day {day.day_index}: {stop.name} - {facts[0].text}")
                picked = True
                break
        if picked:
            continue
        stop_names = [s.name for s in day.stops if s.category != "travel"][:2]
        if stop_names:
            fragments.append(f"Day {day.day_index} in {day.city}: " + ", ".join(stop_names))
            continue
        fragments.append(f"Day {day.day_index} focuses on transfer to {day.city}.")
    return " | ".join(fragments)


def _extract_json_block(text: str) -> dict | None:
    text = text.strip()
    try:
        return json.loads(text)
    except Exception:
        pass
    matches = re.findall(r"\{[\s\S]*\}", text)
    for candidate in matches:
        try:
            return json.loads(candidate)
        except Exception:
            continue
    return None


class LLMNarrator:
    def __init__(self) -> None:
        self.settings = get_settings()
        self.client = httpx.AsyncClient(timeout=self.settings.llm_timeout_s)
        self._hf_generator = None
        self._hf_attempted = False

    def _ensure_hf_generator(self):
        if self._hf_attempted:
            return self._hf_generator
        self._hf_attempted = True
        try:
            import torch
            from transformers import AutoModelForCausalLM, AutoTokenizer, pipeline

            model_name = self.settings.lora_base_model or self.settings.llm_model
            tokenizer = AutoTokenizer.from_pretrained(model_name)
            model = AutoModelForCausalLM.from_pretrained(
                model_name,
                torch_dtype=torch.float16 if torch.cuda.is_available() else torch.float32,
                device_map="auto",
            )
            if self.settings.lora_enabled and self.settings.lora_adapter_path:
                from peft import PeftModel

                model = PeftModel.from_pretrained(model, self.settings.lora_adapter_path)
            self._hf_generator = pipeline("text-generation", model=model, tokenizer=tokenizer, do_sample=False)
        except Exception:
            self._hf_generator = None
        return self._hf_generator

    async def _generate_text(self, prompt: str) -> str:
        backend = self.settings.llm_backend.lower()
        if backend == "hf_local":
            generator = self._ensure_hf_generator()
            if generator is None:
                return ""

            def _run_generation() -> str:
                outputs = generator(prompt, max_new_tokens=280, temperature=0.0)
                text = outputs[0].get("generated_text", "")
                if text.startswith(prompt):
                    text = text[len(prompt) :]
                return text

            return await asyncio.to_thread(_run_generation)

        try:
            resp = await self.client.post(
                f"{self.settings.llm_base_url.rstrip('/')}/api/generate",
                json={
                    "model": self.settings.llm_model,
                    "prompt": prompt,
                    "stream": False,
                    "options": {"temperature": 0.15},
                },
            )
            resp.raise_for_status()
            payload = resp.json()
            return payload.get("response", "")
        except Exception:
            return ""

    async def narrate(
        self,
        plan: ItineraryPlan,
        pois_by_city: dict[str, list[Poi]],
        grounding: GroundingPack | None = None,
    ) -> str:
        grounding = grounding or plan.grounding

        provider_allowed = {poi.name for pois in pois_by_city.values() for poi in pois}
        stop_rows: list[tuple[int, str]] = []
        for day in plan.day_plans:
            for stop in day.stops:
                if stop.category == "travel":
                    continue
                if provider_allowed and stop.name not in provider_allowed:
                    continue
                stop_rows.append((day.day_index, stop.name))

        # If providers do not map directly to day stop labels, keep deterministic fallback.
        if not stop_rows:
            return _fallback_narration(plan)

        fact_text_by_id: dict[str, str] = {}
        allowed_fact_by_stop: dict[tuple[int, str], set[str]] = {}
        route_defaults = grounding.route_facts[:2] if grounding else []

        for day_index, stop_name in stop_rows:
            key = stop_key(day_index, stop_name)
            rows = list((grounding.stop_facts or {}).get(key, [])) if grounding else []
            if not rows:
                rows = route_defaults
            if not rows:
                continue
            allowed_ids: set[str] = set()
            for item in rows:
                fact_text_by_id[item.fact_id] = item.text
                allowed_ids.add(item.fact_id)
            allowed_fact_by_stop[(day_index, stop_name)] = allowed_ids

        if not allowed_fact_by_stop:
            return _fallback_narration(plan)
        if not self.settings.llm_enabled:
            return _fallback_narration(plan)

        allowed_stop_blob = "\n".join(f"- day={day}, stop={name}" for day, name in stop_rows)
        fact_blob_lines = []
        for day, name in stop_rows:
            ids = sorted(allowed_fact_by_stop.get((day, name), set()))
            if ids:
                fact_blob_lines.append(f"* day={day}, stop={name}, fact_ids={','.join(ids)}")
        fact_blob_lines.extend(f"* {fact_id}: {text}" for fact_id, text in sorted(fact_text_by_id.items()))

        prompt = f"""
You are a grounding selector for travel narration.
Rules:
1) Use only stop_name values from ALLOWED_STOPS.
2) For each output note, choose fact_id only from FACT_OPTIONS for that stop.
3) Output strict JSON only:
{{"notes":[{{"day":1,"stop_name":"...","fact_id":"S001"}}]}}

ALLOWED_STOPS:
{allowed_stop_blob}

FACT_OPTIONS:
{chr(10).join(fact_blob_lines)}
""".strip()

        raw = await self._generate_text(prompt)
        parsed = _extract_json_block(raw)
        if not parsed:
            return _fallback_narration(plan)

        notes = parsed.get("notes") or []
        kept: list[str] = []
        for item in notes:
            try:
                day = int(item.get("day"))
            except Exception:
                continue
            stop_name = str(item.get("stop_name") or "").strip()
            fact_id = str(item.get("fact_id") or "").strip()
            allowed_fact_ids = allowed_fact_by_stop.get((day, stop_name), set())
            if fact_id not in allowed_fact_ids:
                continue
            fact_text = fact_text_by_id.get(fact_id)
            if not fact_text:
                continue
            kept.append(f"Day {day}: {stop_name} - {fact_text}")

        if not kept:
            return _fallback_narration(plan)
        return " | ".join(kept[:10])
