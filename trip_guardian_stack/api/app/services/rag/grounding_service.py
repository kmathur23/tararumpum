from __future__ import annotations

from collections import defaultdict

from app.schemas.itinerary import DayPlan, GroundingFact, GroundingPack, LegEssentials, Poi
from app.schemas.trip import TripCreateRequest
from app.services.rag.india_rag import IndiaKnowledgeIndex
from app.services.rag.utils import stop_key


class IndiaGroundingService:
    def __init__(
        self,
        index: IndiaKnowledgeIndex,
        enabled: bool = True,
        route_top_k: int = 8,
        stop_top_k: int = 2,
        max_stop_facts: int = 2,
    ) -> None:
        self.index = index
        self.enabled = enabled
        self.route_top_k = max(1, route_top_k)
        self.stop_top_k = max(1, stop_top_k)
        self.max_stop_facts = max(1, max_stop_facts)

    def build_grounding(
        self,
        request: TripCreateRequest,
        day_plans: list[DayPlan],
        pois_by_city: dict[str, list[Poi]],
        essentials: list[LegEssentials],
    ) -> GroundingPack:
        if not self.enabled or self.index.size <= 0:
            return GroundingPack()

        route_cities = [request.origin] + [city.name for city in request.intermediate_cities] + [request.destination]
        interests = request.preferences.interests or ["culture", "food", "pilgrimage"]
        essentials_categories = sorted(
            {item.category for leg in essentials for item in leg.items if item.category and item.category.strip()}
        )

        route_query = (
            " ".join(route_cities)
            + " "
            + " ".join(interests)
            + " "
            + " ".join(essentials_categories)
            + " roadtrip safety hospitals repairs meal breaks"
        )
        route_hits = self.index.search(
            route_query,
            top_k=self.route_top_k,
            route_cities=route_cities,
            interests=interests + essentials_categories,
        )

        route_facts = [
            GroundingFact(
                fact_id=f"R{idx:02d}",
                city=hit.city,
                source=hit.source,
                text=hit.text,
                score=hit.score,
            )
            for idx, hit in enumerate(route_hits, start=1)
        ]

        stop_facts: dict[str, list[GroundingFact]] = {}
        fact_counter = 1
        dedup_guard: dict[str, set[str]] = defaultdict(set)

        for day in day_plans:
            city_pois = {poi.name.lower() for poi in (pois_by_city.get(day.city) or [])}
            for stop in day.stops:
                if stop.category == "travel":
                    continue
                if stop.name.lower() not in city_pois and stop.category not in {
                    "food",
                    "culture",
                    "pilgrimage",
                    "nature",
                }:
                    # Skip placeholders such as "Explore City".
                    continue

                query = f"{day.city} {stop.name} {stop.category} {' '.join(interests)}"
                hits = self.index.search(
                    query,
                    top_k=self.stop_top_k,
                    route_cities=route_cities,
                    interests=[stop.category] + interests,
                )

                if not hits:
                    hits = route_hits[: self.stop_top_k]

                key = stop_key(day.day_index, stop.name)
                rows: list[GroundingFact] = []
                for hit in hits[: self.max_stop_facts]:
                    if hit.text in dedup_guard[key]:
                        continue
                    dedup_guard[key].add(hit.text)
                    rows.append(
                        GroundingFact(
                            fact_id=f"S{fact_counter:03d}",
                            city=hit.city,
                            source=hit.source,
                            text=hit.text,
                            score=hit.score,
                        )
                    )
                    fact_counter += 1
                if rows:
                    stop_facts[key] = rows

        return GroundingPack(route_facts=route_facts, stop_facts=stop_facts)
