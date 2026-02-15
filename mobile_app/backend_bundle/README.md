# Backend Bundle

This bundle is generated from the main project and is intended to be run with:

```bash
pip install -r requirements.txt
streamlit run app.py --server.address 0.0.0.0 --server.port 8501
```

To use local LLM + RAG defaults:

- Ensure Ollama is running.
- Pull: `llama3.2:1b`, `gemma3:1b`, `gemma3:12b`.
