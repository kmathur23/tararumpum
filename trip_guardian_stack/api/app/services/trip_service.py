from __future__ import annotations

from sqlalchemy import select, update
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.models.itinerary_version import ItineraryVersion
from app.models.trip import Trip
from app.schemas.itinerary import ItineraryPlan
from app.schemas.trip import TripCreateRequest
from app.services.itinerary_engine import DeterministicItineraryEngine
from app.services.narrator import LLMNarrator
from app.services.providers.factory import get_essentials_provider, get_places_provider, get_routing_provider
from app.services.rag import get_grounding_service
from app.services.rewards import RewardsService


class TripService:
    def __init__(self) -> None:
        settings = get_settings()
        self.rewards = RewardsService()
        self.engine = DeterministicItineraryEngine(
            routing_provider=get_routing_provider(),
            places_provider=get_places_provider(),
            essentials_provider=get_essentials_provider(),
            detour_km=settings.essentials_detour_km,
            grounding_service=get_grounding_service(),
        )
        self.narrator = LLMNarrator()

    async def create_trip(self, db: AsyncSession, request: TripCreateRequest) -> tuple[str, str, ItineraryPlan]:
        user = await self.rewards.get_or_create_user(db, request.user_email, request.user_name)

        trip = Trip(
            user_id=user.id,
            origin=request.origin,
            destination=request.destination,
            start_date=request.start_date,
            end_date=request.end_date,
            travel_mode=request.travel_mode.value,
            preferences=request.preferences.model_dump(),
            constraints=request.constraints.model_dump(),
            intermediate_cities=[city.model_dump() for city in request.intermediate_cities],
        )
        db.add(trip)
        await db.flush()

        artifacts = await self.engine.build_plan(trip.id, request)
        narration = await self.narrator.narrate(artifacts.plan, artifacts.pois_by_city, artifacts.plan.grounding)
        plan = artifacts.plan.model_copy(update={"narration": narration})

        version = ItineraryVersion(
            trip_id=trip.id,
            version_number=1,
            plan_json=plan.model_dump(mode="json"),
            explanation="Initial deterministic plan",
            confidence=plan.confidence,
            delay_minutes=0,
            is_active=True,
        )
        db.add(version)

        await db.commit()
        await db.refresh(trip)
        return trip.id, user.id, plan

    async def get_trip_and_active_plan(self, db: AsyncSession, trip_id: str) -> tuple[Trip, ItineraryVersion, ItineraryPlan]:
        row = await db.execute(select(Trip).where(Trip.id == trip_id))
        trip = row.scalar_one_or_none()
        if not trip:
            raise ValueError("Trip not found")

        version_row = await db.execute(
            select(ItineraryVersion)
            .where(ItineraryVersion.trip_id == trip_id, ItineraryVersion.is_active.is_(True))
            .order_by(ItineraryVersion.version_number.desc())
        )
        version = version_row.scalars().first()
        if not version:
            raise ValueError("No itinerary version found")

        plan = ItineraryPlan.model_validate(version.plan_json)
        plan.trip_id = trip.id
        plan.version_id = version.id
        plan.version_number = version.version_number
        return trip, version, plan

    async def create_new_version(
        self,
        db: AsyncSession,
        trip_id: str,
        plan: ItineraryPlan,
        explanation: str,
        confidence: float,
        delay_minutes: int,
    ) -> ItineraryVersion:
        row = await db.execute(
            select(ItineraryVersion)
            .where(ItineraryVersion.trip_id == trip_id)
            .order_by(ItineraryVersion.version_number.desc())
        )
        latest = row.scalars().first()
        next_version = 1 if not latest else latest.version_number + 1

        await db.execute(
            update(ItineraryVersion)
            .where(ItineraryVersion.trip_id == trip_id, ItineraryVersion.is_active.is_(True))
            .values(is_active=False)
        )

        version = ItineraryVersion(
            trip_id=trip_id,
            version_number=next_version,
            plan_json=plan.model_dump(mode="json"),
            explanation=explanation,
            confidence=confidence,
            delay_minutes=delay_minutes,
            is_active=True,
        )
        db.add(version)
        await db.commit()
        await db.refresh(version)
        return version
