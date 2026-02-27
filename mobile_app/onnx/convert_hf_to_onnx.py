#!/usr/bin/env python3
"""
Export a Hugging Face causal LM to ONNX with cache support.

Usage:
  python mobile_app/onnx/convert_hf_to_onnx.py \
    --model-id Qwen/Qwen2.5-1.5B-Instruct \
    --output-dir /tmp/qwen2_onnx
"""

from __future__ import annotations

import argparse
from pathlib import Path


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Export HF causal LM to ONNX")
    parser.add_argument("--model-id", required=True, help="Hugging Face model id or local path")
    parser.add_argument("--output-dir", required=True, help="Output directory for ONNX artifacts")
    parser.add_argument("--revision", default=None, help="Optional model revision")
    parser.add_argument("--trust-remote-code", action="store_true", help="Enable trust_remote_code")
    parser.add_argument("--device", default="cpu", choices=["cpu", "cuda"], help="Export device")
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    output = Path(args.output_dir).expanduser().resolve()
    output.mkdir(parents=True, exist_ok=True)

    from transformers import AutoTokenizer
    from optimum.onnxruntime import ORTModelForCausalLM

    tokenizer = AutoTokenizer.from_pretrained(
        args.model_id,
        revision=args.revision,
        trust_remote_code=args.trust_remote_code,
    )
    tokenizer.save_pretrained(output)

    model = ORTModelForCausalLM.from_pretrained(
        args.model_id,
        export=True,
        use_cache=True,
        revision=args.revision,
        trust_remote_code=args.trust_remote_code,
    )
    model.to(args.device)
    model.save_pretrained(output)

    print(f"ONNX export complete: {output}")


if __name__ == "__main__":
    main()
