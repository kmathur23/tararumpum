from __future__ import annotations

from functools import lru_cache
import json
from pathlib import Path
import re
from typing import Any


DATA_FILE = Path(__file__).resolve().parent.parent / "data" / "india_travel_knowledge.json"


def _tokenize(value: str) -> set[str]:
    tokens = re.findall(r"[a-z0-9]+", value.lower())
    return {token for token in tokens if len(token) > 2}


@lru_cache(maxsize=1)
def _load_docs() -> list[dict[str, Any]]:
    if not DATA_FILE.exists():
        return []
    try:
        with DATA_FILE.open("r", encoding="utf-8") as handle:
            rows = json.load(handle)
    except Exception:
        return []
    if not isinstance(rows, list):
        return []
    return [row for row in rows if isinstance(row, dict)]


def _month_token(month_key: str | None) -> str:
    if not month_key or "-" not in month_key:
        return ""
    part = month_key.split("-", 1)[1]
    return part.zfill(2) if part.isdigit() else ""


def retrieve_india_context(
    source: str,
    destination: str,
    via_cities: list[str],
    interests: list[str],
    month_key: str | None = None,
    top_k: int = 5,
) -> list[dict[str, Any]]:
    via_key = "|||".join([str(item).strip() for item in via_cities if str(item).strip()])
    interest_key = "|||".join([str(item).strip() for item in interests if str(item).strip()])
    rows = _retrieve_india_context_cached(
        source=source.strip(),
        destination=destination.strip(),
        via_key=via_key,
        interest_key=interest_key,
        month_key=str(month_key or ""),
        top_k=max(1, int(top_k)),
    )
    return json.loads(json.dumps(rows))


@lru_cache(maxsize=256)
def _retrieve_india_context_cached(
    source: str,
    destination: str,
    via_key: str,
    interest_key: str,
    month_key: str,
    top_k: int,
) -> list[dict[str, Any]]:
    docs = _load_docs()
    if not docs:
        return []

    via_cities = [item for item in via_key.split("|||") if item]
    interests = [item for item in interest_key.split("|||") if item]
    query_terms = _tokenize(" ".join([source, destination, *via_cities, *interests]))
    month_term = _month_token(month_key)
    results: list[tuple[float, dict[str, Any]]] = []

    for doc in docs:
        title = str(doc.get("title", ""))
        content = str(doc.get("content", ""))
        tags = doc.get("tags", [])
        tags_text = " ".join([str(tag) for tag in tags]) if isinstance(tags, list) else str(tags)
        combined = f"{title} {content} {tags_text}"
        doc_terms = _tokenize(combined)
        if not doc_terms:
            continue

        overlap = len(query_terms.intersection(doc_terms))
        tag_hits = sum(1 for term in query_terms if term in tags_text.lower())
        month_hit = 0
        if month_term and isinstance(doc.get("months"), list):
            month_hit = 1 if month_term in {str(item).zfill(2) for item in doc.get("months", [])} else 0

        score = float(overlap) + (0.6 * float(tag_hits)) + (1.0 * float(month_hit))
        if score <= 0:
            continue
        results.append((score, doc))

    results.sort(key=lambda row: row[0], reverse=True)
    selected = results[: max(1, top_k)]
    output: list[dict[str, Any]] = []
    for rank, (_, doc) in enumerate(selected, start=1):
        output.append(
            {
                "rank": rank,
                "title": str(doc.get("title", "India travel insight")),
                "content": str(doc.get("content", "")),
                "source": str(doc.get("source", "Local India travel knowledge index")),
                "tags": doc.get("tags", []),
            }
        )
    return output


def build_rag_context_text(items: list[dict[str, Any]], limit: int = 4) -> str:
    if not items:
        return ""
    blocks: list[str] = []
    for row in items[: max(1, limit)]:
        title = str(row.get("title", "")).strip()
        content = str(row.get("content", "")).strip()
        if not content:
            continue
        if title:
            blocks.append(f"{title}: {content}")
        else:
            blocks.append(content)
    return "\n".join(blocks)
