# Android On-Device Inference Tuning

## Default local model

- Primary local narration model: `Llama-3.2-3B-Instruct`
- Preferred GGUF quant by device tier:
  - `Q4_K_M`: default for most devices
  - `Q5_K_M`: higher-quality option for high-tier devices
- Ollama fallback remains enabled with `llama3.2`

## Device tier mapping

- `Low`
  - RAM: under 6 GB
  - Context: 2k
  - Threads: 2-3
  - Batch: 128
  - Quant: `Q4_K_M`
- `Mid`
  - RAM: 6-10 GB
  - Context: 4k
  - Threads: 3-4
  - Batch: 256
  - Quant: `Q4_K_M`
- `High`
  - RAM: 10 GB+
  - Context: 8k
  - Threads: 4-6
  - Batch: 512
  - Quant: `Q5_K_M`

## Runtime auto-tune logic

- Prompt budgeter caps prompt size before inference.
- Stable system/output prefix is hashed and reused for llama.cpp prompt-cache files.
- Thermal guard reduces:
  - threads
  - context
  - batch
  - output token limit
- llama.cpp tuning:
  - `--ctx-size` from device tier
  - `-b` from device tier
  - `-t` from estimated performance cores
  - `-ngl` preserved, but capped under thermal pressure
  - `--prompt-cache` and `--prompt-cache-all` enabled
- Ollama tuning:
  - lower-temperature JSON preset
  - strict `num_predict`
  - bounded `num_ctx`
  - bounded `num_keep`

## Generation presets

- `itinerary_json`
  - `temperature`: 0.12
  - `top_p`: 0.82
  - `top_k`: 24-32
  - `repeat_penalty`: 1.06
  - `max_output_tokens`: 256-384
- `chat`
  - moderate defaults

## Caches

- Existing:
  - query -> `GroundingBundle`
- Added:
  - prompt package LRU
  - llama.cpp prefix prompt-cache file
  - identical prompt/model response cache with short TTL

## Benchmark harness

- Test file:
  - `/Users/Kapil.Mathur/Documents/Fun/TaraRumPum/mobile_app/android/app/src/test/java/com/tararumpum/mobile/planner/LlmPerformanceBenchmarkTest.kt`
- Scenarios:
  - `3 days in Goa beaches + nightlife`
  - `2 days Jaipur heritage + food`
  - `Mumbai to Pune road trip 2 scenic stops`
  - `5 days Kerala family friendly`
  - `Delhi 1 day museums + street food (budget)`

## Notes

- This patch optimizes local inference plumbing only.
- It does not change planner decision logic, UI, or RAG retrieval behavior.
- Real TTFT/tokens-sec measurement requires an installed local GGUF model or reachable local Ollama runtime at benchmark time.
