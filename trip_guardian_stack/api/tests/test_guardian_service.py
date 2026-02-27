import datetime as dt

from app.schemas.itinerary import DayPlan, DayStop, ItineraryPlan, LegEssentials
from app.services.guardian import TripGuardianService


def _build_plan() -> ItineraryPlan:
    return ItineraryPlan(
        trip_id="trip-1",
        days_requested=2,
        days_recommended=2,
        route_cities=["Bengaluru", "Mysore"],
        day_plans=[
            DayPlan(
                day_index=1,
                date=dt.date(2026, 2, 20),
                city="Bengaluru",
                summary="Day 1",
                stops=[
                    DayStop(
                        order=1,
                        name="Stop A",
                        city="Bengaluru",
                        category="culture",
                        start_time="09:00",
                        end_time="10:00",
                        note="",
                        provider_id="poi-a",
                    ),
                    DayStop(
                        order=2,
                        name="Stop B",
                        city="Bengaluru",
                        category="food",
                        start_time="10:30",
                        end_time="11:30",
                        note="",
                        provider_id="poi-b",
                    ),
                ],
                travel_legs=[],
            )
        ],
        essentials_along_route=[LegEssentials(leg_index=0, from_city="Bengaluru", to_city="Mysore", items=[])],
        narration="Baseline",
        confidence=0.9,
    )


def test_guardian_monitoring_state_emits_replan_signal():
    service = TripGuardianService()
    state = service.evaluate_monitoring_state(
        eta_drift_minutes=20,
        weather_risk_level="high",
        closed_poi_count=1,
        threshold_minutes=15,
    )
    assert state.should_replan is True
    assert "ETA drift" in state.explanation


def test_guardian_replan_returns_diff_details():
    service = TripGuardianService()
    plan = _build_plan()

    updated, explanation, confidence, diff = service.replan(
        plan,
        delay_minutes=60,
        day_end_time="12:00",
        closed_poi_ids=["poi-b"],
    )

    assert updated.version_number == 2
    assert "Dropped" in explanation or diff["dropped_stop_count"] >= 1
    assert diff["shifted_stop_count"] >= 0
    assert confidence <= 1.0
