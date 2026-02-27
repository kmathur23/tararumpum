from pydantic import BaseModel, Field

from app.schemas.itinerary import ItineraryPlan


class ReplanRequest(BaseModel):
    delay_minutes: int = Field(ge=1, le=1440)
    reason: str = "Running late"
    eta_drift_minutes: int | None = Field(default=None, ge=0, le=1440)
    weather_risk_level: str | None = None
    closed_poi_ids: list[str] = Field(default_factory=list)


class GuardianEvent(BaseModel):
    event_type: str
    threshold_minutes: int
    observed_eta_drift_minutes: int = 0
    weather_risk_level: str | None = None
    closed_poi_count: int = 0
    should_replan: bool = False
    explanation: str


class ReplanDiff(BaseModel):
    shifted_stop_count: int = 0
    dropped_stop_count: int = 0
    dropped_stops: list[str] = Field(default_factory=list)


class ReplanResponse(BaseModel):
    old_version: int
    new_version: int
    explanation: str
    why_changed: list[str] = Field(default_factory=list)
    confidence: float
    monitor_event: GuardianEvent | None = None
    diff: ReplanDiff = Field(default_factory=ReplanDiff)
    plan: ItineraryPlan
