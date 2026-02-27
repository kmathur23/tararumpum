from app.schemas.trip import Constraints
from app.services.constraint_engine import ConstraintEngine


def test_constraint_engine_returns_relaxations_when_infeasible():
    result = ConstraintEngine().validate(
        constraints=Constraints(
            max_walking_km_per_day=0.5,
            day_start_time="09:00",
            day_end_time="10:30",
            accessibility_required=True,
        ),
        route_leg_count=2,
        total_drive_minutes=420,
        requested_days=1,
        destination_stop_candidates=0,
    )

    assert result.feasible is False
    assert result.reasons
    assert result.suggested_relaxations
