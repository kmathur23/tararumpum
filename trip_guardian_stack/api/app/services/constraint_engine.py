from __future__ import annotations

from dataclasses import dataclass

from app.schemas.trip import Constraints


@dataclass
class ConstraintValidationResult:
    feasible: bool
    reasons: list[str]
    suggested_relaxations: list[str]


class ConstraintViolationError(ValueError):
    def __init__(self, result: ConstraintValidationResult):
        super().__init__("Trip constraints are infeasible for this route.")
        self.result = result


def _parse_hhmm(value: str) -> int:
    try:
        hh, mm = value.split(":")
        return int(hh) * 60 + int(mm)
    except Exception:
        return 8 * 60


class ConstraintEngine:
    def validate(
        self,
        *,
        constraints: Constraints,
        route_leg_count: int,
        total_drive_minutes: int,
        requested_days: int,
        destination_stop_candidates: int,
    ) -> ConstraintValidationResult:
        hard_reasons: list[str] = []
        soft_reasons: list[str] = []
        relaxations: list[str] = []

        day_start = _parse_hhmm(constraints.day_start_time)
        day_end = _parse_hhmm(constraints.day_end_time)
        available_minutes = day_end - day_start
        if available_minutes < 180:
            hard_reasons.append("Daily time window is too small (minimum 3 hours required).")
            relaxations.append("Increase day_end_time or start earlier.")

        estimated_walking_per_stop = 1.2
        max_stops_per_day = int(constraints.max_walking_km_per_day / estimated_walking_per_stop)
        if max_stops_per_day < 1:
            hard_reasons.append("Max walking budget/day is too low for even one meaningful stop.")
            relaxations.append("Increase MAX_WALK_KM to at least 1.2 km/day.")

        if constraints.accessibility_required and constraints.max_walking_km_per_day > 10:
            # Accessibility plans should avoid heavy daily walking.
            hard_reasons.append("Accessibility mode conflicts with high walking budget.")
            relaxations.append("Lower MAX_WALK_KM to 6-8 km/day for accessibility mode.")

        avg_drive_per_day = total_drive_minutes / max(1, requested_days)
        if avg_drive_per_day > max(60, available_minutes - 90):
            hard_reasons.append("Drive time/day exceeds available day window after buffers.")
            relaxations.append("Add more days or widen daily travel window.")

        required_non_travel_days = max(1, route_leg_count)
        if requested_days < required_non_travel_days:
            hard_reasons.append("Requested days are less than minimum required legs.")
            relaxations.append(f"Increase trip days to at least {required_non_travel_days}.")

        if destination_stop_candidates == 0:
            soft_reasons.append("No candidate POIs found for selected interests/constraints.")
            relaxations.append("Add broader interests or disable strict avoidances.")

        reasons = hard_reasons + soft_reasons

        return ConstraintValidationResult(
            feasible=len(hard_reasons) == 0,
            reasons=reasons,
            suggested_relaxations=relaxations,
        )
