from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.responses import Response
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.rate_limit import limiter
from app.schemas.itinerary import ItineraryPlan, LegEssentials
from app.schemas.trip import (
    ConstraintFailureResponse,
    Constraints,
    IntermediateCity,
    Preferences,
    TripCreateRequest,
    TripCreateResponse,
    TripReadResponse,
)
from app.services.constraint_engine import ConstraintViolationError
from app.services.export_service import ExportService
from app.services.trip_service import TripService

router = APIRouter()


@router.post("", response_model=TripCreateResponse)
@limiter.limit("20/minute")
async def create_trip(request: Request, payload: TripCreateRequest, db: AsyncSession = Depends(get_db)):
    try:
        service = TripService()
        trip_id, user_id, plan = await service.create_trip(db, payload)
        return TripCreateResponse(trip_id=trip_id, user_id=user_id, plan=plan)
    except ConstraintViolationError as exc:
        detail = ConstraintFailureResponse(
            message="Trip constraints are infeasible for this route.",
            reasons=exc.result.reasons,
            suggested_relaxations=exc.result.suggested_relaxations,
        )
        raise HTTPException(status_code=422, detail=detail.model_dump()) from exc
    except Exception as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc


@router.get("/{trip_id}", response_model=TripReadResponse)
@limiter.limit("60/minute")
async def get_trip(request: Request, trip_id: str, db: AsyncSession = Depends(get_db)):
    try:
        service = TripService()
        trip, _, plan = await service.get_trip_and_active_plan(db, trip_id)
        return TripReadResponse(
            trip_id=trip.id,
            user_id=trip.user_id,
            origin=trip.origin,
            destination=trip.destination,
            start_date=trip.start_date,
            end_date=trip.end_date,
            travel_mode=trip.travel_mode,
            preferences=Preferences.model_validate(trip.preferences),
            constraints=Constraints.model_validate(trip.constraints),
            intermediate_cities=[IntermediateCity.model_validate(item) for item in (trip.intermediate_cities or [])],
            plan=plan,
        )
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc


@router.get("/{trip_id}/essentials", response_model=list[LegEssentials])
@limiter.limit("60/minute")
async def get_essentials(request: Request, trip_id: str, db: AsyncSession = Depends(get_db)):
    try:
        service = TripService()
        _, _, plan = await service.get_trip_and_active_plan(db, trip_id)
        return plan.essentials_along_route
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc


@router.get("/{trip_id}/versions", response_model=list[dict])
@limiter.limit("60/minute")
async def get_versions(request: Request, trip_id: str, db: AsyncSession = Depends(get_db)):
    from sqlalchemy import select

    from app.models.itinerary_version import ItineraryVersion

    rows = await db.execute(
        select(ItineraryVersion)
        .where(ItineraryVersion.trip_id == trip_id)
        .order_by(ItineraryVersion.version_number.desc())
    )
    versions = rows.scalars().all()
    return [
        {
            "version": item.version_number,
            "id": item.id,
            "created_at": item.created_at,
            "delay_minutes": item.delay_minutes,
            "confidence": item.confidence,
            "explanation": item.explanation,
            "is_active": item.is_active,
        }
        for item in versions
    ]


@router.get("/{trip_id}/export/json")
@limiter.limit("20/minute")
async def export_json(request: Request, trip_id: str, db: AsyncSession = Depends(get_db)):
    try:
        service = TripService()
        trip, _, plan = await service.get_trip_and_active_plan(db, trip_id)
        payload = ExportService().build_json_export(trip, plan)
        filename = f"trip-{trip_id}.json"
        return Response(
            content=payload,
            media_type="application/json",
            headers={"Content-Disposition": f"attachment; filename={filename}"},
        )
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc


@router.get("/{trip_id}/export/pdf")
@limiter.limit("20/minute")
async def export_pdf(request: Request, trip_id: str, db: AsyncSession = Depends(get_db)):
    try:
        service = TripService()
        trip, _, plan = await service.get_trip_and_active_plan(db, trip_id)
        payload = ExportService().build_pdf_export(trip, plan)
        filename = f"trip-{trip_id}.pdf"
        return Response(
            content=payload,
            media_type="application/pdf",
            headers={"Content-Disposition": f"attachment; filename={filename}"},
        )
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc
