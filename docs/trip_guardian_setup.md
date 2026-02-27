# Trip Guardian Stack Setup

## Prerequisites
- Docker + Docker Compose
- Optional for local non-docker run:
  - Python 3.11+
  - Node 20+

## Run with Docker (recommended)
From `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack`:

```bash
docker compose up --build
```

Services:
- API: `http://localhost:8000`
- Web: `http://localhost:3000`
- Postgres: `localhost:5432`
- Redis: `localhost:6379`

## API local run
From `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api`:

```bash
python -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --reload --port 8000
```

## Web local run
From `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/web`:

```bash
npm install
npm run dev
```

## Environment variables
- `DATABASE_URL`: SQLAlchemy async URL (Postgres or SQLite)
- `REDIS_URL`: Redis endpoint for cache
- `MAPBOX_TOKEN`: required for production-quality routing/geocoding
- `PLACES_PROVIDER`: `mock` or `overpass`
- `ESSENTIALS_PROVIDER`: `mock` or `overpass`
- `WEATHER_TRAFFIC_PROVIDER`: `mock` or `openmeteo`
- `GUARDIAN_DELAY_THRESHOLD_MIN`: monitor threshold (minutes) to trigger replan recommendation
- `LLM_ENABLED`: `true|false`
- `LLM_BASE_URL`: LLM server endpoint (example local Ollama)
- `LLM_MODEL`: model name for narration
- `LLM_BACKEND`: `ollama|hf_local`
- `RAG_ENABLED`: enable/disable India file-based RAG grounding
- `RAG_DATA_FILE`: JSONL knowledge corpus path (default `app/data/india_knowledge.jsonl`)
- `RAG_ROUTE_TOP_K`: route-level fact retrieval count
- `RAG_STOP_TOP_K`: per-stop fact retrieval count
- `RAG_MAX_STOP_FACTS`: max facts attached to each stop
- `LORA_ENABLED`: enable LoRA adapter in `hf_local` mode
- `LORA_BASE_MODEL`: base HF model name/path
- `LORA_ADAPTER_PATH`: trained adapter directory

See templates:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/.env.example`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api/.env.example`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/web/.env.example`

Extra docs:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/docs/india_rag_lora_pipeline.md`

## Tests
From `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api`:

```bash
pytest -q
```

Covers:
- Deterministic itinerary engine baseline behavior
- Constraint infeasibility checks
- Guardian monitoring + replanning behavior
- Token ledger + redemption flow
