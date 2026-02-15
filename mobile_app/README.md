# TaraRumPum Mobile Package

This folder contains a mobile packaging layout for the itinerary app:

- `android/`: fully native Android app (Jetpack Compose + Room + OSM map + local planner engine).
- `scripts/`: helper scripts for APK build and optional backend bundle export.
- `backend_bundle/`: optional generated Python package (legacy support).

## Architecture

- Native Android screens for login/register/planner/history.
- Native itinerary engine:
  - Nominatim geocoding
  - OSRM routing
  - Overpass POI discovery
  - Local RAG retrieval from `india_travel_knowledge.json`
  - LLM day-plan generation:
    - On-device model first (MediaPipe GenAI, if installed in-app)
    - Ollama fallback (`llama3.2:1b` default with fallbacks)
- Native OSM map rendering (osmdroid) with colored overlays for restaurants/hospitals/repair/fuel/hotels.
- Planner actions:
  - Download itinerary as PDF
  - Share itinerary PDF directly to WhatsApp (or system share sheet fallback)
  - Embedded YouTube inspiration cards per city
  - Progress bar with live planning stages during itinerary generation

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
   - `ollama pull llama3.2:1b`
   - `ollama pull gemma3:1b`
   - `ollama pull gemma3:12b`
2. In the app, open `Local engine settings` and set:
   - `Ollama URL` (e.g. `http://<laptop-ip>:11434/api/generate`)
   - `Llama model` (default: `llama3.2:1b`)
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

Optional endpoint overrides at build time:

```bash
cd mobile_app/android
./gradlew assembleDebug \
  -PNOMINATIM_URL=https://nominatim.openstreetmap.org/search \
  -POSRM_URL=https://router.project-osrm.org/route/v1/driving \
  -POVERPASS_ENDPOINTS=https://overpass-api.de/api/interpreter,https://overpass.kumi.systems/api/interpreter \
  -POLLAMA_URL=http://10.0.2.2:11434/api/generate \
  -PLOCAL_LLM_MODEL=llama3.2:1b \
  -PONDEVICE_MODEL_URL=https://your-model-host/path/model.task \
  -PONDEVICE_MODEL_FILE=gemma3-1b-it-int4.task
```

## Notes on aspect ratio/responsiveness

- Compose layout is responsive for phones/tablets.
- App activity is resizable and supports orientation changes.
- Route map and itinerary sections are all native UI components.
