from __future__ import annotations

import json
import math
import re
from collections import Counter
from dataclasses import dataclass
from pathlib import Path


_WORD_RE = re.compile(r"[a-z0-9]{2,}")


@dataclass(frozen=True)
class KnowledgeDoc:
    doc_id: str
    city: str
    region: str
    tags: tuple[str, ...]
    source: str
    text: str


@dataclass(frozen=True)
class KnowledgeHit:
    doc_id: str
    city: str
    source: str
    text: str
    score: float


class IndiaKnowledgeIndex:
    """File-based India travel index with in-memory lexical ranking."""

    def __init__(self, data_file: str | Path) -> None:
        self.data_file = self._resolve_data_file(data_file)
        self.docs: list[KnowledgeDoc] = []
        self._doc_tf: list[Counter[str]] = []
        self._doc_len: list[int] = []
        self._idf: dict[str, float] = {}
        self._avg_len: float = 1.0
        self._k1 = 1.5
        self._b = 0.75
        self._load()

    @staticmethod
    def _resolve_data_file(data_file: str | Path) -> Path:
        candidate = Path(data_file)
        if candidate.is_file():
            return candidate
        app_dir = Path(__file__).resolve().parents[2]
        fallback = app_dir / "data" / "india_knowledge.jsonl"
        if fallback.is_file():
            return fallback
        return candidate

    @staticmethod
    def _tokenize(text: str) -> list[str]:
        return [match.group(0) for match in _WORD_RE.finditer((text or "").lower())]

    @property
    def size(self) -> int:
        return len(self.docs)

    def _load(self) -> None:
        if not self.data_file.is_file():
            return

        docs: list[KnowledgeDoc] = []
        with self.data_file.open("r", encoding="utf-8") as handle:
            for idx, line in enumerate(handle, start=1):
                raw = line.strip()
                if not raw:
                    continue
                try:
                    row = json.loads(raw)
                except json.JSONDecodeError:
                    continue
                record_id = str(row.get("id") or f"doc-{idx}")
                city = str(row.get("city") or "India")
                region = str(row.get("region") or "")
                tags = tuple(str(tag).strip().lower() for tag in (row.get("tags") or []) if str(tag).strip())
                source = str(row.get("source") or "india_rag")

                fact_rows = row.get("facts")
                if isinstance(fact_rows, list):
                    texts = [str(item).strip() for item in fact_rows if str(item).strip()]
                else:
                    one = str(row.get("fact") or row.get("text") or "").strip()
                    texts = [one] if one else []

                for fact_idx, fact_text in enumerate(texts, start=1):
                    doc_id = record_id if len(texts) == 1 else f"{record_id}-{fact_idx}"
                    docs.append(
                        KnowledgeDoc(
                            doc_id=doc_id,
                            city=city,
                            region=region,
                            tags=tags,
                            source=source,
                            text=fact_text,
                        )
                    )

        self.docs = docs
        self._build_stats()

    def _build_stats(self) -> None:
        if not self.docs:
            self._doc_tf = []
            self._doc_len = []
            self._idf = {}
            self._avg_len = 1.0
            return

        doc_tf: list[Counter[str]] = []
        doc_len: list[int] = []
        df: Counter[str] = Counter()

        for doc in self.docs:
            token_source = " ".join([doc.city, doc.region, " ".join(doc.tags), doc.text])
            tokens = self._tokenize(token_source)
            tf = Counter(tokens)
            doc_tf.append(tf)
            doc_len.append(sum(tf.values()))
            for token in tf.keys():
                df[token] += 1

        total_docs = len(self.docs)
        idf: dict[str, float] = {}
        for token, freq in df.items():
            # BM25 smoothed idf.
            idf[token] = math.log(1 + (total_docs - freq + 0.5) / (freq + 0.5))

        self._doc_tf = doc_tf
        self._doc_len = doc_len
        self._idf = idf
        self._avg_len = max(1.0, sum(doc_len) / len(doc_len))

    def search(
        self,
        query: str,
        top_k: int = 6,
        route_cities: list[str] | None = None,
        interests: list[str] | None = None,
    ) -> list[KnowledgeHit]:
        if not self.docs:
            return []

        route_cities = route_cities or []
        interests = interests or []
        route_set = {item.strip().lower() for item in route_cities if item and item.strip()}
        interest_set = {item.strip().lower() for item in interests if item and item.strip()}

        query_tokens = self._tokenize(query)
        if not query_tokens:
            query_tokens = self._tokenize(" ".join(route_set) + " " + " ".join(interest_set))

        scored: list[KnowledgeHit] = []
        for idx, doc in enumerate(self.docs):
            tf = self._doc_tf[idx]
            score = 0.0

            for token in query_tokens:
                freq = tf.get(token, 0)
                if freq <= 0:
                    continue
                idf = self._idf.get(token, 0.0)
                norm = freq + self._k1 * (1 - self._b + self._b * (self._doc_len[idx] / self._avg_len))
                score += idf * ((freq * (self._k1 + 1)) / max(norm, 1e-9))

            if route_set and doc.city.lower() in route_set:
                score += 1.15
            if interest_set:
                overlap = len(set(doc.tags).intersection(interest_set))
                if overlap:
                    score += overlap * 0.35

            if score <= 0:
                continue

            scored.append(
                KnowledgeHit(
                    doc_id=doc.doc_id,
                    city=doc.city,
                    source=doc.source,
                    text=doc.text,
                    score=round(score, 6),
                )
            )

        scored.sort(key=lambda item: (-item.score, item.city.lower(), item.doc_id))
        if top_k <= 0:
            return scored
        return scored[:top_k]
