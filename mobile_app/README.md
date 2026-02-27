# TaraRumPum Mobile Package

This folder contains a mobile packaging layout for the itinerary app:

- `android/`: fully native Android app (Jetpack Compose + Room + OSM map + local planner engine).
- `scripts/`: helper scripts for APK build and optional backend bundle export.
- `backend_bundle/`: optional generated Python package (legacy support).

## Architecture

- Native Android screens for login/register/planner/history.
- Hybrid itinerary engine:
  - FastAPI backend integration (`/api/v1/trips`) for primary itinerary generation
  - Automatic fallback to native deterministic planner when backend is unavailable
- Native planner capabilities:
  - Nominatim geocoding
  - OSRM routing
  - Overpass POI discovery
  - File-backed RAG store seeded from `india_travel_knowledge.json`
    - Stored as `files/rag/india_travel_knowledge.db.json`
    - In-memory token index + in-memory query cache
    - No vector database
    - Grounded retrieval bundle:
      - Route facts (`Rxx`)
      - Day/stop facts (`Sxxx`)
      - LLM notes constrained to retrieved fact IDs only
  - Offline geospatial POI index (`india_offline_poi.json`)
    - In-memory grid-cell index for near/along-route filtering
    - Offline-first lookup for restaurants/hospitals/repair/fuel/hotels/tourist points
    - Falls back to Overpass only when offline coverage is insufficient
  - LLM day-plan generation:
    - On-device model first (MediaPipe GenAI, if installed in-app)
    - Optional native `llama.cpp` path for GGUF models (if binary is provided)
    - Ollama fallback (`gemma3:1b` default with fallbacks)
    - LoRA-first model preference when available (`LOCAL_LORA_MODEL`)
    - Explicit KV-cache controls for Ollama: `num_ctx` + `num_keep`
- Native OSM map rendering (osmdroid) with colored overlays for restaurants/hospitals/repair/fuel/hotels.
- POI fetch optimizations:
  - Parallel category fetch (restaurants/hospitals/repair/fuel/hotels)
  - Parallel Overpass mirror probing with in-memory LRU cache
  - Known-city geocode fast path + network fallbacks
  - Adaptive on-the-fly tuning from stage telemetry (POI/LLM/routing latency)
    - Auto-switches between fast/balanced/quality runtime profiles in memory

## ONNX conversion path

- Explicit ONNX conversion + quantization scripts are available in:
  - `mobile_app/onnx/convert_hf_to_onnx.py`
  - `mobile_app/onnx/quantize_onnx.py`
  - `mobile_app/onnx/README.md`
- This gives a reproducible path to export India-focused models to ONNX with cache support.
- For this native Android app, WASM is not the recommended runtime path.
- Planner actions:
  - Download itinerary as PDF
  - Share itinerary PDF directly to WhatsApp (or system share sheet fallback)
  - Embedded YouTube inspiration cards per city
  - Progress bar with live planning stages during itinerary generation

## Runtime data mode

- Local Room DB defaults to in-memory mode for faster runtime (`IN_MEMORY_DB=true`).
- This means local login/history data resets when app process is fully closed.
- To persist on-disk DB, build with:

```bash
IN_MEMORY_DB=false ./mobile_app/scripts/build_apk.sh
```

## FastAPI backend integration (optional)

- Default Android backend URL is disabled for local-first performance (`FASTAPI_BASE_URL=""`).
- Enable backend mode by passing `-PFASTAPI_BASE_URL=http://10.0.2.2:8000/api/v1` at build time.
- The app sends:
  - origin/destination
  - dates
  - intermediate cities
  - pace/interests
- The app maps backend itinerary output into native UI cards/timelines/maps.
- Feedback tab syncs to backend token ledger when trip sync is available.
- If backend is unreachable, itinerary generation falls back to local planner automatically.

## Runtime setup (for LLM)

### Option 2 (implemented): On-device model install in app

1. Open `Local engine settings` in the app.
2. Set:
   - `Model download URL` (direct URL to a `.task` model file)
   - `Model file name` (example: `gemma3-1b-it-int4.task`)
3. Tap `Install model`.
4. Once installed, planner uses this on-device model first.

## PDF + WhatsApp integration

- After generating an itinerary, use:
  - `Download PDF` to export in device storage
  - `Send on WhatsApp` to share the same PDF
- If WhatsApp is not installed, app opens the regular Android share chooser.

### Ollama fallback (optional)

1. Start Ollama and pull fast + fallback models:
   - `ollama pull gemma3:1b`
   - `ollama pull llama3.2:1b`
   - `ollama pull gemma3:12b`
2. In the app, open `Local engine settings` and set:
   - `Ollama URL` (e.g. `http://<laptop-ip>:11434/api/generate`)
   - `Llama model` (default: `gemma3:1b`)
3. If Ollama is unreachable, app falls back to deterministic day planning.

Security note:
- Cleartext HTTP is restricted to `localhost`, `127.0.0.1`, and `10.0.2.2`.
- For device-to-laptop Ollama on LAN IP, prefer HTTPS or update network security policy.

## Build APK

Run:

```bash
./mobile_app/scripts/build_apk.sh
```

APK output (debug):

`mobile_app/android/app/build/outputs/apk/debug/app-debug.apk`

## Build deployment artifacts (Release APK + AAB)

Run:

```bash
./mobile_app/scripts/build_deploy.sh
```

Artifacts are copied to:

`mobile_app/dist/`

Notes:
- If no release signing config is set, script also creates a debug-keystore signed installable APK (`*-debugsigned-*.apk`) plus an unsigned release APK (`*-unsigned-*.apk`).
- AAB output is suitable for Play Console upload after signing workflow.

Optional endpoint overrides at build time:

```bash
cd mobile_app/android
./gradlew assembleDebug \
  -PNOMINATIM_URL=https://nominatim.openstreetmap.org/search \
  -POSRM_URL=https://router.project-osrm.org/route/v1/driving \
  -POVERPASS_ENDPOINTS=https://overpass-api.de/api/interpreter,https://overpass.kumi.systems/api/interpreter \
  -POLLAMA_URL=http://10.0.2.2:11434/api/generate \
  -PLOCAL_LLM_MODEL=gemma3:1b \
  -PLOCAL_LORA_MODEL=tararumpum-grounded-lora:latest \
  -PLOCAL_LLAMACPP_BIN=/data/local/tmp/llama-cli \
  -PLOCAL_LLAMACPP_GPU_LAYERS=18 \
  -PLOCAL_LLAMACPP_THREADS=6 \
  -POLLAMA_NUM_CTX=2048 \
  -POLLAMA_NUM_KEEP=256 \
  -PONDEVICE_MODEL_URL=https://your-model-host/path/model.task \
  -PONDEVICE_MODEL_FILE=gemma3-1b-it-int4.task \
  -PFASTAPI_BASE_URL=http://10.0.2.2:8000/api/v1
```

## Notes on aspect ratio/responsiveness

- Compose layout is responsive for phones/tablets.
- App activity is resizable and supports orientation changes.
- Route map and itinerary sections are all native UI components.
