# Trip Guardian Stack Architecture

## Overview
This module lives at:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/api`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack/web`

It is isolated from the existing Streamlit and Android code.

## Backend (FastAPI)
- Framework: FastAPI + Pydantic v2
- Persistence: SQLAlchemy async models
- DB target: Postgres (Docker), SQLite fallback for local/tests
- Cache: Redis (`app/core/cache.py`) with in-memory fallback
- Rate limit: `slowapi` (`app/core/rate_limit.py`)

### Core modules
- `app/services/itinerary_engine.py`
  - Deterministic baseline planner
  - Day-by-day stops + travel legs + buffers
  - Intermediate cities + stay day handling
  - Energy-profile aware pacing (walking tolerance / heat / crowd / rest preference)
  - Along-route essentials per leg
  - RAG grounding bundle generation (route facts + stop facts)
- `app/services/narrator.py`
  - Optional LLM narration layer
  - Constrained to provider-returned POI names and retrieved fact IDs
  - Falls back to deterministic narration on invalid output/errors
- `app/services/rag/india_rag.py`
  - File-based India travel index
  - In-memory lexical retrieval (route-city and interest boosted)
- `app/services/rag/grounding_service.py`
  - Builds route-aware grounded facts for each day stop
- `app/services/guardian.py`
  - Monitoring-state evaluator (ETA drift/weather/closures)
  - Replan for delay simulations
  - Generates new itinerary version + explanation + confidence
  - Produces plan-diff metadata (shifted/dropped stops)
- `app/services/constraint_engine.py`
  - Validates feasibility before finalizing itinerary
  - Returns explicit reasons + suggested relaxations
- `app/services/rewards.py`
  - Feedback rewards
  - Token ledger balance
  - Premium trial redemption
- `app/services/export_service.py`
  - Offline pack export as PDF + JSON

### Provider abstraction
- `RoutingProvider`: implemented by `MapboxRoutingProvider`
- `PlacesProvider`: `MockPlacesProvider` or `OverpassPlacesEssentialsProvider`
- `EssentialsProvider`: `MockEssentialsProvider` or `OverpassPlacesEssentialsProvider`
- `WeatherTrafficProvider`: `MockWeatherTrafficProvider` or `OpenMeteoWeatherTrafficProvider`
- Controlled by env flags:
  - `PLACES_PROVIDER=mock|overpass`
  - `ESSENTIALS_PROVIDER=mock|overpass`
  - `WEATHER_TRAFFIC_PROVIDER=mock|openmeteo`

### India RAG + LoRA
- Corpus file: `app/data/india_knowledge.jsonl`
- Runtime flags:
  - `RAG_ENABLED`, `RAG_DATA_FILE`, `RAG_ROUTE_TOP_K`, `RAG_STOP_TOP_K`, `RAG_MAX_STOP_FACTS`
  - `LLM_BACKEND=ollama|hf_local`
  - `LORA_ENABLED`, `LORA_BASE_MODEL`, `LORA_ADAPTER_PATH`

## Frontend (Next.js)
- App router pages:
  - `/create-trip`
  - `/itinerary/[tripId]`
  - `/essentials/[tripId]`
  - `/guardian/[tripId]`
  - `/feedback/[tripId]`
  - `/export/[tripId]`
- Typed API contracts in `web/lib/types.ts`

## Data model
- `users`
- `trips`
- `itinerary_versions` (versioned plans, one active)
- `feedback`
- `token_ledger`

## Guardian mode flow
1. User creates trip -> version 1 saved.
2. Optional monitor check polls weather/traffic provider for route legs.
3. User sends delay minutes (and optional closures/weather context).
4. Guardian shifts schedule, drops overflow or closed stops.
5. New version saved active, old version archived.
6. Response includes explanation, confidence, and plan A vs plan B diff.
