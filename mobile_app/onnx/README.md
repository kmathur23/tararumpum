# ONNX Runtime Conversion Path (Explicit)

This folder defines a practical path to convert an HF causal LLM to ONNX, quantize it, and package artifacts for mobile/backend runtime experiments.

## Why this exists

- Keep an explicit conversion workflow in repo.
- Avoid ad-hoc manual conversion steps.
- Enable future ORT-based runtime options.

## What this currently provides

1. `convert_hf_to_onnx.py`
   - Exports a causal LM from Hugging Face to ONNX.
   - Enables `use_cache=True` (KV cache graph support in export).
2. `quantize_onnx.py`
   - Dynamic INT8 quantization for exported ONNX model files.
3. Output contract
   - `model.onnx` (or equivalent exported graph files)
   - tokenizer files (`tokenizer.json`, `tokenizer_config.json`, vocab)

## Prerequisites

```bash
python -m venv .venv
source .venv/bin/activate
pip install --upgrade pip
pip install optimum[onnxruntime] transformers onnxruntime onnx
```

## Export command

```bash
python mobile_app/onnx/convert_hf_to_onnx.py \
  --model-id Qwen/Qwen2.5-1.5B-Instruct \
  --output-dir /tmp/qwen2_onnx
```

## Quantize command

```bash
python mobile_app/onnx/quantize_onnx.py \
  --input-model /tmp/qwen2_onnx/model.onnx \
  --output-model /tmp/qwen2_onnx/model.int8.onnx
```

## KV cache controls

For current app runtime (Ollama fallback), explicit KV-related controls are wired via:

- `num_ctx`
- `num_keep`

These are controlled through build properties:

- `-POLLAMA_NUM_CTX=2048`
- `-POLLAMA_NUM_KEEP=256`

## WASM note

WASM is useful for browser/web deployments.  
For this native Android app, WASM is generally not the optimal path. Native backends (MediaPipe/NNAPI/GPU or ONNX Runtime native) are better for latency and battery.
