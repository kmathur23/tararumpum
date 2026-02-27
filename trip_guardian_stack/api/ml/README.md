# India RAG + LoRA Pipeline

This folder contains the second-stage model tuning pipeline for itinerary narration grounding.

## Goal

1. Keep deterministic planner + provider POIs as source of truth.
2. Use India file-based RAG (`app/data/india_knowledge.jsonl`) for retrieval.
3. Fine-tune a small model with LoRA for narrative style and fact selection.

## Install ML deps

```bash
cd /Users/Kapil.Mathur/Documents/Fun/TaraRumPum
pip install -r trip_guardian_stack/api/ml/requirements-ml.txt
```

## 1) Prepare SFT dataset

Use exported trip JSON files from `/api/v1/trips/{trip_id}/export/json`.

```bash
python trip_guardian_stack/api/ml/lora/prepare_dataset.py \
  --plans-dir /path/to/exported/json \
  --output-file trip_guardian_stack/api/ml/data/lora_train.jsonl
```

The output format is OpenAI-style chat JSONL (`messages`) for SFT.

## 2) Train LoRA adapter

```bash
python trip_guardian_stack/api/ml/lora/train_lora.py \
  --base-model meta-llama/Llama-3.2-1B-Instruct \
  --dataset trip_guardian_stack/api/ml/data/lora_train.jsonl \
  --output-dir trip_guardian_stack/api/ml/artifacts/lora-llama32-1b \
  --epochs 2 --batch-size 2 --grad-accum 8 --use-4bit
```

## 3) Run inference with adapter

```bash
python trip_guardian_stack/api/ml/lora/infer_lora.py \
  --base-model meta-llama/Llama-3.2-1B-Instruct \
  --adapter-path trip_guardian_stack/api/ml/artifacts/lora-llama32-1b \
  --prompt "Output strict JSON only: {\"notes\":[...]}"
```

## Runtime integration

Set API env values:

```bash
LLM_ENABLED=true
LLM_BACKEND=hf_local
LORA_ENABLED=true
LORA_BASE_MODEL=meta-llama/Llama-3.2-1B-Instruct
LORA_ADAPTER_PATH=/absolute/path/to/lora-adapter
```

If these are not set, API keeps the default Ollama-compatible narrator backend.
