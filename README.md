# TaraRumPum - Open-Source AI Travel Itinerary App (Streamlit)

## Stack (open source)
- Streamlit (UI)
- SQLite (local storage)
- Local LLM (optional): Ollama + Llama/Gemma (`llama3.2:1b`, `gemma3:1b`, `gemma3:12b`)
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
# ollama pull llama3.2:1b
# ollama pull gemma3:1b
# ollama pull gemma3:12b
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

## Local planner configuration
- Technical planner options are hidden from end users in the UI and optimized by default.
- Auto model order prefers fast local inference first (`llama3.2:1b`) with Gemma fallback.
- Override via env vars:
```bash
export OLLAMA_URL="http://localhost:11434/api/generate"
export OLLAMA_MODEL="llama3.2:1b"
export FAST_LOCAL_LLM_MODEL="llama3.2:1b"
export QUALITY_LOCAL_LLM_MODEL="gemma3:12b"
export OLLAMA_TIMEOUT_SEC="40"
```

## Inference speed tuning
- Built-in speed features:
  - LLM response cache (TTL-based)
  - KV/context reuse for repeated prompts
  - Optional ONNX runtime backend (with automatic Ollama fallback)
  - Reduced quick-mode token budgets for first response
- Optional env tuning:
```bash
export ENABLE_LLM_RESPONSE_CACHE="1"
export LLM_RESPONSE_CACHE_TTL_SEC="900"
export ENABLE_KV_CONTEXT_CACHE="1"
export OLLAMA_KEEP_ALIVE="30m"
export OLLAMA_MAX_TOKENS="260"
export OLLAMA_NUM_CTX="1536"
export OLLAMA_NUM_BATCH="128"
export OLLAMA_NUM_THREAD="8"
# set only if you want to force it (otherwise Ollama default is used)
# export OLLAMA_NUM_GPU="1"
```
- ONNX backend (optional):
```bash
pip install onnxruntime-genai
export ONNX_MODEL_DIR="/absolute/path/to/onnx-model"
```
- If ONNX runtime is unavailable or misconfigured, the app now retries automatically on Ollama.

## Local-first hosting mode
- You can run the app in local-only mode (no public web APIs from the app code paths):
```bash
export LOCAL_ONLY_MODE="1"
```
- In this mode, configure local services:
```bash
export NOMINATIM_URL="http://localhost:8088/search"
export OSRM_URL="http://localhost:5000/route/v1/driving"
export OVERPASS_ENDPOINTS="http://localhost:12345/api/interpreter"
```
- Optional local map tiles:
```bash
export LOCAL_TILE_URL="http://localhost:8080/styles/osm-bright/{z}/{x}/{y}.png"
export LOCAL_TILE_ATTR="Local tile server"
```
- Optional local media for embedded day-wise videos and images:
```bash
export LOCAL_MEDIA_DIR="/absolute/path/to/local_media"
```
  - Put `.mp4/.webm/.mov/.m4v` videos and image files (`.jpg/.jpeg/.png/.webp`) in that folder.
  - In `LOCAL_ONLY_MODE`, the app uses these local files and skips YouTube/Wikipedia calls.

## YouTube integration (optional)
- To show direct playable YouTube videos in the Inspiration tab, set:
```bash
export YOUTUBE_API_KEY="your_google_api_key"
```
- Without this key, the app falls back to curated YouTube link discovery.
- The app renders embeddable videos directly where available.

## Android mobile package
- Mobile packaging is available in `mobile_app/`:
  - `mobile_app/android/`: fully native Android app (Compose + Room + OSM + local planner engine).
  - `mobile_app/scripts/package_backend_bundle.sh`: create deployable backend bundle.
  - `mobile_app/scripts/build_apk.sh`: build debug APK (requires Android SDK + JDK 17+).
- Expected APK output:
  - `mobile_app/android/app/build/outputs/apk/debug/app-debug.apk`
