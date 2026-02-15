# TaraRumPum Mobile Package

This folder contains a mobile packaging layout for the itinerary app:

- `android/`: Android shell app (WebView) that loads the Streamlit planner UI.
- `scripts/`: helper scripts for backend bundling and APK build.
- `backend_bundle/`: generated local backend package (created by script).

## Architecture

- Android app renders the existing Streamlit frontend.
- Local/host backend serves itinerary APIs and UI.
- RAG + local LLM inference stays in Python backend (`travel_app/services/*`).

## Backend setup (local)

1. Start Ollama and pull fast + fallback models:
   - `ollama pull llama3.2:1b`
   - `ollama pull gemma3:1b`
   - `ollama pull gemma3:12b`
2. Start the Streamlit app from project root:
   - `streamlit run app.py --server.address 0.0.0.0 --server.port 8501`
3. On Android device, use your laptop LAN IP in `BuildConfig` URL if needed.

## Build APK

Run:

```bash
./mobile_app/scripts/build_apk.sh
```

APK output (debug):

`mobile_app/android/app/build/outputs/apk/debug/app-debug.apk`

Optional custom backend URL at build time:

```bash
cd mobile_app/android
./gradlew assembleDebug -PSTREAMLIT_BASE_URL=http://192.168.1.10:8501
```

## Notes on aspect ratio/responsiveness

- App uses a full-screen WebView with pull-to-refresh.
- Web settings enable wide viewport + overview mode for phones/tablets.
- Activity is resizable and supports orientation changes.
