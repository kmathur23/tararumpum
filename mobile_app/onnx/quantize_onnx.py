#!/usr/bin/env python3
"""
Dynamic INT8 quantization for ONNX LLM graph files.

Usage:
  python mobile_app/onnx/quantize_onnx.py \
    --input-model /tmp/qwen2_onnx/model.onnx \
    --output-model /tmp/qwen2_onnx/model.int8.onnx
"""

from __future__ import annotations

import argparse
from pathlib import Path


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Quantize ONNX model to INT8 (dynamic)")
    parser.add_argument("--input-model", required=True, help="Path to input ONNX model")
    parser.add_argument("--output-model", required=True, help="Path to output ONNX model")
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    in_path = Path(args.input_model).expanduser().resolve()
    out_path = Path(args.output_model).expanduser().resolve()
    out_path.parent.mkdir(parents=True, exist_ok=True)

    if not in_path.exists():
        raise SystemExit(f"Input model not found: {in_path}")

    from onnxruntime.quantization import QuantType, quantize_dynamic

    quantize_dynamic(
        model_input=str(in_path),
        model_output=str(out_path),
        weight_type=QuantType.QInt8,
    )
    print(f"Quantized model saved to: {out_path}")


if __name__ == "__main__":
    main()
