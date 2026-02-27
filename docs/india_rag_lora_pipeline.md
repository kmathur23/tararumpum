# India POI RAG + LoRA Grounding Pipeline

## Objective

Provide high-accuracy India itinerary narration with strict grounding:

1. Deterministic planner + providers remain the source of POIs and route legs.
2. File-based India RAG enriches route/stop context.
3. LLM layer only selects facts from retrieved fact IDs.
4. LoRA fine-tune improves style while preserving grounding behavior.

## Runtime architecture

Backend path:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/app/services/itinerary_engine.py`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/app/services/rag/india_rag.py`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/app/services/rag/grounding_service.py`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/app/services/narrator.py`

Flow:
1. Deterministic engine builds route, day plans, essentials.
2. IndiaGroundingService retrieves route facts + stop facts from file corpus.
3. Narrator sends only allowed `stop_name` + `fact_id` options to LLM.
4. API validates output and assembles final narration from fact IDs.

This prevents POI hallucinations in final narration text.

## Corpus

Primary corpus:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/app/data/india_knowledge.jsonl`

Format per JSONL row:
```json
{
  "id": "mysuru-food-01",
  "city": "Mysuru",
  "region": "Karnataka",
  "tags": ["food", "culture"],
  "fact": "Mysuru food stops are known for dose varieties...",
  "source": "india_travel_pack_v1"
}
```

## Environment controls

- `RAG_ENABLED=true|false`
- `RAG_DATA_FILE=app/data/india_knowledge.jsonl`
- `RAG_ROUTE_TOP_K=8`
- `RAG_STOP_TOP_K=2`
- `RAG_MAX_STOP_FACTS=2`
- `LLM_BACKEND=ollama|hf_local`
- `LORA_ENABLED=true|false`
- `LORA_BASE_MODEL=<hf model>`
- `LORA_ADAPTER_PATH=<adapter dir>`

## LoRA training pipeline

Scripts:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/ml/lora/prepare_dataset.py`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/ml/lora/train_lora.py`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/ml/lora/infer_lora.py`

Steps:
1. Export trip JSON from API.
2. Build SFT dataset from grounded stop/fact pairs.
3. Train LoRA adapter on base 1B model.
4. Set runtime env to `LLM_BACKEND=hf_local` + adapter path.

## Validation

Unit tests:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/tests/test_india_rag.py`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/tests/test_itinerary_engine.py`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/tests/test_token_ledger.py`
