from __future__ import annotations

import asyncio

from fastapi import APIRouter, Depends, HTTPException, Request
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.core.database import get_db
from app.core.rate_limit import limiter
from app.schemas.guardian import GuardianEvent, ReplanDiff, ReplanRequest, ReplanResponse
from app.services.guardian import TripGuardianService
from app.services.providers.factory import get_weather_traffic_provider
from app.services.trip_service import TripService

router = APIRouter()


@router.get("/{trip_id}/guardian/monitor", response_model=GuardianEvent)
@limiter.limit("60/minute")
async def monitor_trip(
    request: Request,
    trip_id: str,
    db: AsyncSession = Depends(get_db),
):
    service = TripService()
    guardian = TripGuardianService()
    weather_traffic = get_weather_traffic_provider()
    settings = get_settings()
    try:
        trip, _, plan = await service.get_trip_and_active_plan(db, trip_id)
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc

    leg_pairs: list[tuple[str, str]] = []
    for day in plan.day_plans:
        for leg in day.travel_legs:
            leg_pairs.append((leg.from_city, leg.to_city))
    if not leg_pairs:
        leg_pairs = list(zip(plan.route_cities, plan.route_cities[1:]))

    max_drift = 0
    closure_count = 0
    weather_priority = {"low": 0, "medium": 1, "high": 2, "severe": 3}
    max_weather = "low"
    statuses = await asyncio.gather(
        *(weather_traffic.get_leg_status(origin, destination, trip.travel_mode) for origin, destination in leg_pairs[:4]),
        return_exceptions=True,
    )
    for status in statuses:
        if isinstance(status, Exception):
            continue
        max_drift = max(max_drift, status.eta_drift_minutes)
        closure_count += status.closure_count
        if weather_priority.get(status.weather_risk_level, 0) > weather_priority.get(max_weather, 0):
            max_weather = status.weather_risk_level

    monitor = guardian.evaluate_monitoring_state(
        eta_drift_minutes=max_drift,
        weather_risk_level=max_weather,
        closed_poi_count=closure_count,
        threshold_minutes=settings.guardian_delay_threshold_min,
    )
    return GuardianEvent(
        event_type="trip_status_check",
        threshold_minutes=monitor.threshold_minutes,
        observed_eta_drift_minutes=monitor.observed_eta_drift_minutes,
        weather_risk_level=monitor.weather_risk_level,
        closed_poi_count=monitor.closed_poi_count,
        should_replan=monitor.should_replan,
        explanation=monitor.explanation,
    )


@router.post("/{trip_id}/guardian/replan", response_model=ReplanResponse)
@limiter.limit("30/minute")
async def replan_trip(
    request: Request,
    trip_id: str,
    payload: ReplanRequest,
    db: AsyncSession = Depends(get_db),
):
    service = TripService()
    guardian = TripGuardianService()
    settings = get_settings()

    try:
        trip, active_version, plan = await service.get_trip_and_active_plan(db, trip_id)
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc

    monitor = guardian.evaluate_monitoring_state(
        eta_drift_minutes=payload.eta_drift_minutes or payload.delay_minutes,
        weather_risk_level=payload.weather_risk_level,
        closed_poi_count=len(payload.closed_poi_ids),
        threshold_minutes=settings.guardian_delay_threshold_min,
    )

    day_end = (trip.constraints or {}).get("day_end_time", "20:00")
    updated, explanation, confidence, diff = guardian.replan(
        plan,
        payload.delay_minutes,
        day_end,
        closed_poi_ids=payload.closed_poi_ids,
    )

    new_version = await service.create_new_version(
        db,
        trip_id,
        updated,
        explanation=payload.reason + ": " + explanation,
        confidence=confidence,
        delay_minutes=payload.delay_minutes,
    )

    updated.version_id = new_version.id
    updated.version_number = new_version.version_number

    why_changed = [monitor.explanation]
    if diff.get("dropped_stop_count", 0) > 0:
        why_changed.append(f"Dropped {diff['dropped_stop_count']} stops to maintain day-end feasibility.")
    if payload.closed_poi_ids:
        why_changed.append(f"Excluded {len(payload.closed_poi_ids)} closed POIs.")

    return ReplanResponse(
        old_version=active_version.version_number,
        new_version=new_version.version_number,
        explanation=payload.reason + ": " + explanation,
        why_changed=why_changed,
        confidence=confidence,
        monitor_event=GuardianEvent(
            event_type="trip_status_check",
            threshold_minutes=monitor.threshold_minutes,
            observed_eta_drift_minutes=monitor.observed_eta_drift_minutes,
            weather_risk_level=monitor.weather_risk_level,
            closed_poi_count=monitor.closed_poi_count,
            should_replan=monitor.should_replan,
            explanation=monitor.explanation,
        ),
        diff=ReplanDiff(
            shifted_stop_count=int(diff.get("shifted_stop_count", 0)),
            dropped_stop_count=int(diff.get("dropped_stop_count", 0)),
            dropped_stops=list(diff.get("dropped_stops", [])),
        ),
        plan=updated,
    )
