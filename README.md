# TaraRumPum - Open-Source AI Travel Itinerary App (Streamlit)

## Stack (open source)
- Streamlit (UI)
- SQLite (local storage)
- Local LLM (optional): Ollama + Gemma 3 270M (`gemma3:270m`)
- OpenStreetMap services:
  - Nominatim (geocoding)
  - OSRM (routing)
  - Overpass (POI discovery)
- Folium + streamlit-folium (route map overlays)

## Features in this MVP
- User registration/login
- AI-style itinerary generation based on trip pace and preferences
- Best transport suggestion based on route distance and style
- Route overlays for restaurants, hospitals, repair shops, and hotels
- Satellite-style route map option (with street fallback)
- Tourist stop recommendations at destination
- Recent search history (last 3) for quick re-run
- Feedback form with token rewards
- Monthly Pro activation model (`YYYY-MM`) for premium features
- Reviewer profile with optional public contact sharing
- Business portal for restaurant/hotel/repair listing submissions (basic/priority)
- Inspiration tab with:
  - destination-specific YouTube travel videos/search links
  - place image cards (Wikipedia) with best-time guidance

## Project structure
```
travel_app/
  core/        # auth, session, sqlite persistence
  services/    # open map data + itinerary generation
  ui/          # streamlit page renderers and navigation
pages/         # thin streamlit entrypoints (call ui render())
utils/         # backward-compatible shim imports
tests/         # automated tests
```

## Run
```bash
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
# Optional local planner model:
# ollama pull gemma3:270m
streamlit run app.py
```

## Notes
- This uses free OSM public endpoints. For production scale, host your own Nominatim/Overpass/OSRM or use managed alternatives.
- Current payment model is simulated (no gateway yet).
- SQLite file: `users.db`.

## Timeout/Fallback hardening
- Overpass queries now use retry + mirror endpoint failover and degrade gracefully (empty POI list) instead of failing itinerary generation.
- You can point the app to your own hosted services for reliability:
```bash
export NOMINATIM_URL="https://your-nominatim/search"
export OSRM_URL="https://your-osrm/route/v1/driving"
export OVERPASS_ENDPOINTS="https://your-overpass/api/interpreter,https://backup-overpass/api/interpreter"
```

## Gemma planner configuration
- The itinerary page includes a toggle: `Use Gemma 3 270M planner`.
- Default model: `gemma3:270m` on `http://localhost:11434/api/generate`.
- Override via env vars:
```bash
export OLLAMA_URL="http://localhost:11434/api/generate"
export OLLAMA_MODEL="gemma3:270m"
export OLLAMA_TIMEOUT_SEC="45"
```

## YouTube integration (optional)
- To show direct playable YouTube videos in the Inspiration tab, set:
```bash
export YOUTUBE_API_KEY="your_google_api_key"
```
- Without this key, the app shows curated YouTube search links from popular travel creators.
- In the app, enable `Embed videos` inside the Inspiration tab to play videos inline.
