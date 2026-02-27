from __future__ import annotations

import asyncio
import datetime as dt
import math
from dataclasses import dataclass

from app.schemas.itinerary import (
    Coord,
    DayPlan,
    DayStop,
    DecisionReason,
    EssentialItem,
    GroundingPack,
    ItineraryPlan,
    LegEssentials,
    Poi,
    RejectedOption,
    TravelLeg,
)
from app.schemas.trip import TripCreateRequest
from app.services.constraint_engine import ConstraintEngine, ConstraintViolationError
from app.services.providers import EssentialsProvider, PlacesProvider, ProviderPoi, RouteResult, RoutingProvider
from app.services.rag.grounding_service import IndiaGroundingService


def _parse_hhmm(value: str) -> int:
    parts = value.split(":")
    if len(parts) != 2:
        return 8 * 60
    return int(parts[0]) * 60 + int(parts[1])


def _fmt_hhmm(total_min: int) -> str:
    value = max(0, total_min)
    hh = (value // 60) % 24
    mm = value % 60
    return f"{hh:02d}:{mm:02d}"


def _poi_to_schema(poi: ProviderPoi) -> Poi:
    return Poi(
        provider_id=poi.provider_id,
        name=poi.name,
        category=poi.category,
        city=poi.city,
        coord=Coord(lat=poi.lat, lng=poi.lng),
        score=poi.score,
        metadata=poi.metadata,
    )


def _build_poi_decision(
    *,
    day_idx: int,
    order: int,
    city: str,
    poi: ProviderPoi,
    interests: list[str],
    alternatives: list[ProviderPoi],
) -> DecisionReason:
    matched = [poi.category] if poi.category in interests else []
    rejected = [
        RejectedOption(
            option_name=item.name,
            reason="Lower rank for this day slot.",
        )
        for item in alternatives[:2]
        if item.name != poi.name
    ]
    return DecisionReason(
        decision_id=f"D{day_idx:02d}-S{order:02d}",
        target_name=poi.name,
        target_type="poi",
        reason=f"Selected in {city} from provider-ranked POIs within daily time and walking constraints.",
        matched_preferences=matched,
        rejected_options=rejected,
        source_refs=[f"provider:{poi.provider_id}"],
    )


@dataclass
class PlannerArtifacts:
    plan: ItineraryPlan
    pois_by_city: dict[str, list[Poi]]


class DeterministicItineraryEngine:
    def __init__(
        self,
        routing_provider: RoutingProvider,
        places_provider: PlacesProvider,
        essentials_provider: EssentialsProvider,
        detour_km: float,
        grounding_service: IndiaGroundingService | None = None,
    ) -> None:
        self.routing_provider = routing_provider
        self.places_provider = places_provider
        self.essentials_provider = essentials_provider
        self.detour_km = detour_km
        self.grounding_service = grounding_service
        self.constraint_engine = ConstraintEngine()

    async def _fetch_city_pois(self, city: str, interests: list[str], limit: int = 7) -> list[ProviderPoi]:
        items = await self.places_provider.search_city_pois(city, interests, limit=limit)
        return [item for item in items if item.name and item.name.strip()]

    async def build_plan(self, trip_id: str | None, request: TripCreateRequest) -> PlannerArtifacts:
        route_cities = [request.origin] + [c.name for c in request.intermediate_cities] + [request.destination]
        leg_tasks = [
            self.routing_provider.get_route(route_cities[idx], route_cities[idx + 1], request.travel_mode.value)
            for idx in range(len(route_cities) - 1)
        ]
        legs: list[RouteResult] = list(await asyncio.gather(*leg_tasks))

        requested_days = max(1, (request.end_date - request.start_date).days + 1)
        stay_map = {c.name: c.stay_days for c in request.intermediate_cities}

        travel_hours = sum(leg.duration_min for leg in legs) / 60
        min_days = len(legs) + sum(max(0, stay_map.get(city, 0)) for city in route_cities)
        pace = request.preferences.pace.lower()
        pace_adjustment = 1 if pace == "relaxed" else (-1 if pace in {"fast", "packed"} else 0)
        heuristic_days = math.ceil(travel_hours / 6.5) + max(1, len(route_cities) - 1) + pace_adjustment
        recommended_days = max(min_days, heuristic_days, 1)
        final_days = max(requested_days, recommended_days)

        blueprint: list[dict] = []
        for idx, leg in enumerate(legs):
            blueprint.append({"type": "travel", "leg": leg})
            arrival = route_cities[idx + 1]
            for _ in range(max(0, stay_map.get(arrival, 0))):
                blueprint.append({"type": "stay", "city": arrival})

        if not blueprint:
            blueprint = [{"type": "stay", "city": request.destination}]

        while len(blueprint) < final_days:
            blueprint.append({"type": "stay", "city": request.destination})

        interests = request.preferences.interests or ["culture", "food", "pilgrimage"]
        city_cache: dict[str, list[ProviderPoi]] = {}
        city_schema_cache: dict[str, list[Poi]] = {}
        city_poi_cursor: dict[str, int] = {}

        # Prefetch POIs for all potential city stops in parallel.
        city_prefetch = sorted({item.get("city") for item in blueprint if item.get("city")}.union(route_cities[1:]))
        if city_prefetch:
            prefetch_results = await asyncio.gather(
                *(self._fetch_city_pois(city, interests) for city in city_prefetch),
                return_exceptions=True,
            )
            for city, result in zip(city_prefetch, prefetch_results):
                if isinstance(result, Exception):
                    city_cache[city] = []
                else:
                    city_cache[city] = result
                city_schema_cache[city] = [_poi_to_schema(item) for item in city_cache[city]]
                city_poi_cursor[city] = 0

        validation = self.constraint_engine.validate(
            constraints=request.constraints,
            route_leg_count=len(legs),
            total_drive_minutes=sum(leg.duration_min for leg in legs),
            requested_days=requested_days,
            destination_stop_candidates=len(city_cache.get(request.destination, [])),
        )
        if not validation.feasible:
            raise ConstraintViolationError(validation)

        day_plans: list[DayPlan] = []
        decision_log: list[DecisionReason] = []
        day_start = _parse_hhmm(request.constraints.day_start_time)
        day_end = _parse_hhmm(request.constraints.day_end_time)
        # Approximate walking load per stop and cap stops/day by user constraint + user energy profile.
        energy = request.preferences.energy_profile
        energy_budget_factor = (
            energy.walking_tolerance + energy.crowd_tolerance + (11 - energy.heat_sensitivity)
        ) / 18.0
        energy_budget_factor = min(1.25, max(0.55, energy_budget_factor))
        max_stops_per_day = max(
            1,
            int((request.constraints.max_walking_km_per_day / 1.2) * energy_budget_factor),
        )

        for day_idx, slot in enumerate(blueprint[:final_days], start=1):
            date = request.start_date + dt.timedelta(days=day_idx - 1)
            stops: list[DayStop] = []
            travel_leg_schemas: list[TravelLeg] = []
            order = 1

            if slot["type"] == "travel":
                leg: RouteResult = slot["leg"]
                city = leg.to_city
                travel_leg_schemas.append(
                    TravelLeg(
                        from_city=leg.from_city,
                        to_city=leg.to_city,
                        mode=leg.mode,
                        distance_km=round(leg.distance_km, 1),
                        duration_min=leg.duration_min,
                        buffer_min=15,
                        polyline=leg.polyline,
                    )
                )
                decision_log.append(
                    DecisionReason(
                        decision_id=f"D{day_idx:02d}-L01",
                        target_name=f"{leg.from_city} -> {leg.to_city}",
                        target_type="travel_leg",
                        reason=(
                            "Selected route from routing provider based on travel mode,"
                            " with fixed buffer for uncertainty."
                        ),
                        matched_preferences=[request.travel_mode.value],
                        source_refs=[f"routing:{leg.from_city}->{leg.to_city}"],
                    )
                )

                cursor = day_start
                stops.append(
                    DayStop(
                        order=order,
                        name=f"Depart {leg.from_city}",
                        city=leg.from_city,
                        category="travel",
                        start_time=_fmt_hhmm(cursor),
                        end_time=_fmt_hhmm(cursor + 15),
                        note=f"Start via {leg.mode}",
                    )
                )
                order += 1
                cursor += leg.duration_min + 20

                if city not in city_cache:
                    city_cache[city] = await self._fetch_city_pois(city, interests)
                    city_schema_cache[city] = [_poi_to_schema(item) for item in city_cache[city]]
                    city_poi_cursor[city] = 0

                poi_rows = city_cache.get(city, [])
                idx_cursor = city_poi_cursor.get(city, 0)
                added = 0
                while idx_cursor < len(poi_rows) and added < min(3, max_stops_per_day):
                    poi = poi_rows[idx_cursor]
                    idx_cursor += 1
                    duration = 90
                    if cursor + duration > day_end:
                        break
                    note_parts = []
                    dishes = poi.metadata.get("recommended_dishes") if isinstance(poi.metadata, dict) else None
                    if dishes:
                        note_parts.append("Try: " + ", ".join(dishes[:2]))
                    stops.append(
                        DayStop(
                            order=order,
                            name=poi.name,
                            city=city,
                            category=poi.category,
                            start_time=_fmt_hhmm(cursor),
                            end_time=_fmt_hhmm(cursor + duration),
                            note=" | ".join(note_parts),
                            provider_id=poi.provider_id,
                        )
                    )
                    decision_log.append(
                        _build_poi_decision(
                            day_idx=day_idx,
                            order=order,
                            city=city,
                            poi=poi,
                            interests=interests,
                            alternatives=poi_rows[idx_cursor : idx_cursor + 2],
                        )
                    )
                    order += 1
                    cursor += duration + 20
                    added += 1
                city_poi_cursor[city] = idx_cursor

                if energy.rest_preference >= 7 and order > 2 and cursor + 45 <= day_end:
                    stops.append(
                        DayStop(
                            order=order,
                            name=f"Recovery break in {city}",
                            city=city,
                            category="rest",
                            start_time=_fmt_hhmm(cursor),
                            end_time=_fmt_hhmm(cursor + 45),
                            note="Planned buffer for comfort and fatigue management.",
                        )
                    )
                    decision_log.append(
                        DecisionReason(
                            decision_id=f"D{day_idx:02d}-R{order:02d}",
                            target_name=f"Recovery break in {city}",
                            target_type="comfort_break",
                            reason="Inserted due to high rest preference in traveler energy profile.",
                            matched_preferences=["rest_preference"],
                            source_refs=["profile:energy"],
                        )
                    )
                    order += 1
                    cursor += 60

                summary = f"Travel {leg.from_city} -> {leg.to_city} and cover key nearby stops"
            else:
                city = slot["city"]
                if city not in city_cache:
                    city_cache[city] = await self._fetch_city_pois(city, interests)
                    city_schema_cache[city] = [_poi_to_schema(item) for item in city_cache[city]]
                    city_poi_cursor[city] = 0

                cursor = day_start
                poi_rows = city_cache.get(city, [])
                idx_cursor = city_poi_cursor.get(city, 0)
                added = 0
                while idx_cursor < len(poi_rows) and added < min(4, max_stops_per_day):
                    poi = poi_rows[idx_cursor]
                    idx_cursor += 1
                    duration = 100 if poi.category == "culture" else 80
                    if cursor + duration > day_end:
                        break
                    note_parts = []
                    dishes = poi.metadata.get("recommended_dishes") if isinstance(poi.metadata, dict) else None
                    if dishes:
                        note_parts.append("Try: " + ", ".join(dishes[:2]))
                    stops.append(
                        DayStop(
                            order=order,
                            name=poi.name,
                            city=city,
                            category=poi.category,
                            start_time=_fmt_hhmm(cursor),
                            end_time=_fmt_hhmm(cursor + duration),
                            note=" | ".join(note_parts),
                            provider_id=poi.provider_id,
                        )
                    )
                    decision_log.append(
                        _build_poi_decision(
                            day_idx=day_idx,
                            order=order,
                            city=city,
                            poi=poi,
                            interests=interests,
                            alternatives=poi_rows[idx_cursor : idx_cursor + 2],
                        )
                    )
                    order += 1
                    cursor += duration + 20
                    added += 1
                city_poi_cursor[city] = idx_cursor

                if energy.rest_preference >= 7 and order > 2 and cursor + 45 <= day_end:
                    stops.append(
                        DayStop(
                            order=order,
                            name=f"Recovery break in {city}",
                            city=city,
                            category="rest",
                            start_time=_fmt_hhmm(cursor),
                            end_time=_fmt_hhmm(cursor + 45),
                            note="Planned buffer for comfort and fatigue management.",
                        )
                    )
                    decision_log.append(
                        DecisionReason(
                            decision_id=f"D{day_idx:02d}-R{order:02d}",
                            target_name=f"Recovery break in {city}",
                            target_type="comfort_break",
                            reason="Inserted due to high rest preference in traveler energy profile.",
                            matched_preferences=["rest_preference"],
                            source_refs=["profile:energy"],
                        )
                    )
                    order += 1
                    cursor += 60

                if not stops:
                    stops.append(
                        DayStop(
                            order=1,
                            name=f"Explore {city}",
                            city=city,
                            category="explore",
                            start_time=request.constraints.day_start_time,
                            end_time=request.constraints.day_end_time,
                            note="Leisure and local exploration",
                        )
                    )
                    decision_log.append(
                        DecisionReason(
                            decision_id=f"D{day_idx:02d}-S01",
                            target_name=f"Explore {city}",
                            target_type="fallback",
                            reason="No provider POIs fit constraints for this slot; inserted generic exploration block.",
                            matched_preferences=[],
                            rejected_options=[],
                            source_refs=[],
                        )
                    )

                summary = f"City immersion day in {city}"

            day_plans.append(
                DayPlan(
                    day_index=day_idx,
                    date=date,
                    city=city,
                    summary=summary,
                    stops=stops,
                    travel_legs=travel_leg_schemas,
                )
            )

        essentials: list[LegEssentials] = []
        essential_results = await asyncio.gather(
            *(
                self.essentials_provider.search_along_route(
                    leg.from_city,
                    leg.to_city,
                    leg.geometry,
                    detour_km=self.detour_km,
                    limit_per_category=5,
                )
                for leg in legs
            ),
            return_exceptions=True,
        )
        for idx, leg in enumerate(legs):
            items = essential_results[idx]
            if isinstance(items, Exception):
                items = []
            essential_rows = [
                EssentialItem(
                    category=item.category,
                    name=item.name,
                    city=item.city,
                    distance_from_route_km=round(
                        float(item.metadata.get("distance_from_route_km", 0.0))
                        if isinstance(item.metadata, dict)
                        else 0.0,
                        2,
                    ),
                    coord=Coord(lat=item.lat, lng=item.lng),
                    phone=item.phone,
                    metadata=item.metadata,
                )
                for item in items
            ]
            essentials.append(
                LegEssentials(
                    leg_index=idx,
                    from_city=leg.from_city,
                    to_city=leg.to_city,
                    items=essential_rows,
                )
            )
            for item in essential_rows[:4]:
                decision_log.append(
                    DecisionReason(
                        decision_id=f"E{idx + 1:02d}-{item.category[:3].upper()}",
                        target_name=item.name,
                        target_type="essential",
                        reason=(
                            f"Included as {item.category} within detour threshold"
                            f" ({self.detour_km:.1f} km) on leg {leg.from_city}->{leg.to_city}."
                        ),
                        matched_preferences=[item.category],
                        source_refs=[f"provider:{item.category}"],
                    )
                )

        grounding = (
            self.grounding_service.build_grounding(request, day_plans, city_schema_cache, essentials)
            if self.grounding_service
            else None
        )

        plan = ItineraryPlan(
            trip_id=trip_id,
            days_requested=requested_days,
            days_recommended=recommended_days,
            route_cities=route_cities,
            day_plans=day_plans,
            essentials_along_route=essentials,
            grounding=grounding or GroundingPack(),
            decision_log=decision_log,
            narration="Deterministic baseline itinerary generated from provider POIs.",
            confidence=0.82,
        )

        return PlannerArtifacts(plan=plan, pois_by_city=city_schema_cache)
