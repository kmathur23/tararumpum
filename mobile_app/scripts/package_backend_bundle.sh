#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
OUT_DIR="$ROOT_DIR/mobile_app/backend_bundle"

rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR"

cp "$ROOT_DIR/app.py" "$OUT_DIR/"
cp "$ROOT_DIR/requirements.txt" "$OUT_DIR/"
cp -R "$ROOT_DIR/pages" "$OUT_DIR/"
cp -R "$ROOT_DIR/travel_app" "$OUT_DIR/"
find "$OUT_DIR" -type d -name "__pycache__" -prune -exec rm -rf {} +
find "$OUT_DIR" -type f -name "*.pyc" -delete

cat >"$OUT_DIR/README.md" <<'EOF'
# Backend Bundle

This bundle is generated from the main project and is intended to be run with:

```bash
pip install -r requirements.txt
streamlit run app.py --server.address 0.0.0.0 --server.port 8501
```

To use local LLM + RAG defaults:

- Ensure Ollama is running.
- Pull: `llama3.2:1b`, `gemma3:1b`, `gemma3:12b`.
EOF

echo "Backend bundle created at: $OUT_DIR"
