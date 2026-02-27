from __future__ import annotations

from functools import lru_cache

from app.core.config import get_settings
from app.services.rag.grounding_service import IndiaGroundingService
from app.services.rag.india_rag import IndiaKnowledgeIndex


@lru_cache(maxsize=1)
def get_grounding_service() -> IndiaGroundingService:
    settings = get_settings()
    index = IndiaKnowledgeIndex(settings.rag_data_file)
    return IndiaGroundingService(
        index=index,
        enabled=settings.rag_enabled,
        route_top_k=settings.rag_route_top_k,
        stop_top_k=settings.rag_stop_top_k,
        max_stop_facts=settings.rag_max_stop_facts,
    )
