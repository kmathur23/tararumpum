import datetime as dt

import pytest

from app.schemas.trip import Constraints, IntermediateCity, Preferences, TripCreateRequest
from app.services.constraint_engine import ConstraintViolationError
from app.services.itinerary_engine import DeterministicItineraryEngine
from app.services.providers.base import ProviderPoi, RouteResult


class StubRoutingProvider:
    async def get_route(self, origin: str, destination: str, mode: str) -> RouteResult:
        return RouteResult(
            from_city=origin,
            to_city=destination,
            mode=mode,
            distance_km=120.0,
            duration_min=150,
            geometry=[(12.0, 77.0), (12.5, 77.5)],
            polyline="abc",
        )


class StubPlacesProvider:
    async def search_city_pois(self, city: str, interests: list[str], limit: int = 5):
        return [
            ProviderPoi(
                provider_id=f"poi-{city}-{i}",
                name=f"{city} POI {i}",
                category=interests[i % len(interests)] if interests else "culture",
                city=city,
                lat=12.0 + i * 0.01,
                lng=77.0 + i * 0.01,
                metadata={"recommended_dishes": ["Dish A", "Dish B"]} if i % 2 == 0 else {},
            )
            for i in range(limit)
        ]


class StubEssentialsProvider:
    async def search_along_route(self, from_city, to_city, geometry, detour_km, limit_per_category=5):
        return [
            ProviderPoi(
                provider_id="h1",
                name="City Hospital",
                category="hospital",
                city=from_city,
                lat=12.2,
                lng=77.2,
                metadata={"distance_from_route_km": 2.3},
            ),
            ProviderPoi(
                provider_id="r1",
                name="Route Restaurant",
                category="restaurant",
                city=to_city,
                lat=12.3,
                lng=77.3,
                metadata={"distance_from_route_km": 1.2, "recommended_dishes": ["Biryani"]},
            ),
        ]


@pytest.mark.asyncio
async def test_engine_builds_daywise_plan_with_legs_and_essentials():
    engine = DeterministicItineraryEngine(
        routing_provider=StubRoutingProvider(),
        places_provider=StubPlacesProvider(),
        essentials_provider=StubEssentialsProvider(),
        detour_km=10.0,
    )

    req = TripCreateRequest(
        user_email="user@example.com",
        user_name="User",
        origin="Bengaluru",
        destination="Mysore",
        start_date=dt.date(2026, 2, 20),
        end_date=dt.date(2026, 2, 22),
        travel_mode="car",
        preferences=Preferences(interests=["culture", "food"], pace="balanced"),
        constraints=Constraints(max_walking_km_per_day=8, day_start_time="08:00", day_end_time="20:00"),
        intermediate_cities=[IntermediateCity(name="Ramanagara", stay_days=1)],
    )

    artifacts = await engine.build_plan("trip-1", req)
    plan = artifacts.plan

    assert plan.trip_id == "trip-1"
    assert plan.route_cities == ["Bengaluru", "Ramanagara", "Mysore"]
    assert len(plan.day_plans) >= 3
    assert any(day.travel_legs for day in plan.day_plans)
    assert len(plan.essentials_along_route) == 2
    assert plan.essentials_along_route[0].items[0].category in {"hospital", "restaurant", "repair", "hotel"}
    assert plan.day_plans[0].stops[0].start_time <= plan.day_plans[0].stops[0].end_time
    assert plan.decision_log


@pytest.mark.asyncio
async def test_engine_rejects_infeasible_constraints():
    engine = DeterministicItineraryEngine(
        routing_provider=StubRoutingProvider(),
        places_provider=StubPlacesProvider(),
        essentials_provider=StubEssentialsProvider(),
        detour_km=10.0,
    )

    req = TripCreateRequest(
        user_email="user@example.com",
        user_name="User",
        origin="Bengaluru",
        destination="Mysore",
        start_date=dt.date(2026, 2, 20),
        end_date=dt.date(2026, 2, 20),
        travel_mode="car",
        preferences=Preferences(interests=["culture", "food"], pace="balanced"),
        constraints=Constraints(
            max_walking_km_per_day=0.5,
            day_start_time="08:00",
            day_end_time="09:00",
            accessibility_required=True,
        ),
        intermediate_cities=[],
    )

    with pytest.raises(ConstraintViolationError):
        await engine.build_plan("trip-2", req)
