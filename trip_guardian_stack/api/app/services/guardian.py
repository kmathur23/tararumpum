from __future__ import annotations

from dataclasses import dataclass

from app.schemas.itinerary import DayStop, ItineraryPlan


def _parse_hhmm(value: str) -> int:
    hh, mm = value.split(":")
    return int(hh) * 60 + int(mm)


def _fmt_hhmm(total_min: int) -> str:
    hh = (total_min // 60) % 24
    mm = total_min % 60
    return f"{hh:02d}:{mm:02d}"


@dataclass
class MonitorState:
    should_replan: bool
    explanation: str
    observed_eta_drift_minutes: int
    threshold_minutes: int
    weather_risk_level: str | None = None
    closed_poi_count: int = 0


class TripGuardianService:
    def evaluate_monitoring_state(
        self,
        *,
        eta_drift_minutes: int = 0,
        weather_risk_level: str | None = None,
        closed_poi_count: int = 0,
        threshold_minutes: int = 15,
    ) -> MonitorState:
        high_weather = (weather_risk_level or "").lower() in {"high", "severe", "extreme"}
        should_replan = eta_drift_minutes >= threshold_minutes or closed_poi_count > 0 or high_weather
        reasons: list[str] = []
        if eta_drift_minutes >= threshold_minutes:
            reasons.append(f"ETA drift is {eta_drift_minutes} min (>= {threshold_minutes} min threshold)")
        if closed_poi_count > 0:
            reasons.append(f"{closed_poi_count} selected POIs reported unavailable")
        if high_weather:
            reasons.append(f"Weather risk level is {weather_risk_level}")
        if not reasons:
            reasons.append("No major deviation from baseline plan")
        return MonitorState(
            should_replan=should_replan,
            explanation="; ".join(reasons),
            observed_eta_drift_minutes=max(0, eta_drift_minutes),
            threshold_minutes=threshold_minutes,
            weather_risk_level=weather_risk_level,
            closed_poi_count=max(0, closed_poi_count),
        )

    def replan(
        self,
        plan: ItineraryPlan,
        delay_minutes: int,
        day_end_time: str = "20:00",
        closed_poi_ids: list[str] | None = None,
    ) -> tuple[ItineraryPlan, str, float, dict]:
        updated = plan.model_copy(deep=True)
        updated.version_number = plan.version_number + 1

        day_end_min = _parse_hhmm(day_end_time)
        dropped: list[str] = []
        total = 0
        shifted_count = 0
        closed_ids = set(closed_poi_ids or [])

        for day in updated.day_plans:
            shifted_stops: list[DayStop] = []
            for stop in day.stops:
                total += 1
                if stop.provider_id and stop.provider_id in closed_ids:
                    dropped.append(f"Day {day.day_index}: {stop.name} (closed)")
                    continue
                start = _parse_hhmm(stop.start_time) + delay_minutes
                end = _parse_hhmm(stop.end_time) + delay_minutes
                if end > day_end_min:
                    dropped.append(f"Day {day.day_index}: {stop.name}")
                    continue
                shifted_stops.append(
                    DayStop(
                        **{
                            **stop.model_dump(),
                            "start_time": _fmt_hhmm(start),
                            "end_time": _fmt_hhmm(end),
                        }
                    )
                )
                shifted_count += 1
            day.stops = shifted_stops

        dropped_count = len(dropped)
        if dropped_count == 0:
            explanation = (
                f"Shifted activities by {delay_minutes} minutes. No stops removed;"
                " buffers absorbed the delay."
            )
            confidence = 0.92
        else:
            explanation = (
                f"Applied {delay_minutes}-minute delay. Removed {dropped_count} low-priority stops"
                f" to keep trip within day-end limit ({day_end_time})."
            )
            confidence = max(0.45, 1.0 - (dropped_count / max(1, total)))

        updated.confidence = confidence
        updated.narration = f"{updated.narration} | Guardian: {explanation}"
        details = {
            "shifted_stop_count": shifted_count,
            "dropped_stop_count": dropped_count,
            "dropped_stops": dropped[:8],
        }
        return (
            updated,
            explanation + (" Dropped: " + "; ".join(dropped[:6]) if dropped else ""),
            confidence,
            details,
        )
