# Trip Guardian Stack (FastAPI + Next.js)

This folder contains a complete itinerary builder web app:
- FastAPI backend (`/api`)
- Next.js frontend (`/web`)
- Docker Compose local stack (`docker-compose.yml`)

## Quick start

```bash
cd /Users/Kapil.Mathur/Documents/Fun/TaraRumPum/trip_guardian_stack
docker compose up --build
```

Open:
- Web: http://localhost:3000
- API docs: http://localhost:8000/docs

Detailed docs:
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/docs/trip_guardian_architecture.md`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/docs/trip_guardian_setup.md`
- `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/docs/india_rag_lora_pipeline.md`

Recent implementation highlights:
- Constraint feasibility engine with actionable relaxations (`422` response on infeasible input).
- Energy-profile aware planning (comfort/fatigue aware stop density and rest-break injection).
- Explainable decision metadata (`decision_log`) attached to each itinerary.
- Trip Guardian monitor endpoint (`GET /api/v1/trips/{trip_id}/guardian/monitor`) using weather/traffic provider abstraction.
- Trip Guardian replan now returns plan-diff metadata (shifted/dropped stops) and explicit "why changed".
