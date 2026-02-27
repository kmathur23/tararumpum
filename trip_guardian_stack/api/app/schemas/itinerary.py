import datetime as dt
from pydantic import BaseModel, Field


class Coord(BaseModel):
    lat: float
    lng: float


class Poi(BaseModel):
    provider_id: str
    name: str
    category: str
    city: str
    coord: Coord
    score: float = 0.0
    metadata: dict = Field(default_factory=dict)


class TravelLeg(BaseModel):
    from_city: str
    to_city: str
    mode: str
    distance_km: float
    duration_min: int
    buffer_min: int = 15
    polyline: str | None = None


class DayStop(BaseModel):
    order: int
    name: str
    city: str
    category: str
    start_time: str
    end_time: str
    note: str = ""
    provider_id: str | None = None


class DayPlan(BaseModel):
    day_index: int
    date: dt.date
    city: str
    summary: str
    stops: list[DayStop]
    travel_legs: list[TravelLeg] = Field(default_factory=list)


class EssentialItem(BaseModel):
    category: str
    name: str
    city: str
    distance_from_route_km: float
    coord: Coord
    phone: str | None = None
    metadata: dict = Field(default_factory=dict)


class LegEssentials(BaseModel):
    leg_index: int
    from_city: str
    to_city: str
    items: list[EssentialItem]


class GroundingFact(BaseModel):
    fact_id: str
    text: str
    city: str | None = None
    source: str | None = None
    score: float = 0.0


class GroundingPack(BaseModel):
    route_facts: list[GroundingFact] = Field(default_factory=list)
    stop_facts: dict[str, list[GroundingFact]] = Field(default_factory=dict)


class RejectedOption(BaseModel):
    option_name: str
    reason: str


class DecisionReason(BaseModel):
    decision_id: str
    target_name: str
    target_type: str
    reason: str
    matched_preferences: list[str] = Field(default_factory=list)
    rejected_options: list[RejectedOption] = Field(default_factory=list)
    source_refs: list[str] = Field(default_factory=list)


class ItineraryPlan(BaseModel):
    trip_id: str | None = None
    version_id: str | None = None
    version_number: int = 1
    days_requested: int
    days_recommended: int
    route_cities: list[str]
    day_plans: list[DayPlan]
    essentials_along_route: list[LegEssentials]
    grounding: GroundingPack = Field(default_factory=GroundingPack)
    decision_log: list[DecisionReason] = Field(default_factory=list)
    narration: str
    confidence: float = 1.0
