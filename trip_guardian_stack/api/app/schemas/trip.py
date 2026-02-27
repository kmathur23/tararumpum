import datetime as dt
from pydantic import BaseModel, Field, field_validator

from app.schemas.common import TravelMode
from app.schemas.itinerary import ItineraryPlan


class IntermediateCity(BaseModel):
    name: str = Field(min_length=2, max_length=120)
    stay_days: int = Field(default=0, ge=0, le=14)


class EnergyProfile(BaseModel):
    walking_tolerance: int = Field(default=6, ge=1, le=10)
    heat_sensitivity: int = Field(default=5, ge=1, le=10)
    crowd_tolerance: int = Field(default=6, ge=1, le=10)
    rest_preference: int = Field(default=5, ge=1, le=10)


class Preferences(BaseModel):
    interests: list[str] = Field(default_factory=list)
    pace: str = Field(default="balanced")
    energy_profile: EnergyProfile = Field(default_factory=EnergyProfile)


class Constraints(BaseModel):
    max_walking_km_per_day: float = Field(default=6.0, ge=0.5, le=30)
    day_start_time: str = Field(default="08:00")
    day_end_time: str = Field(default="20:00")
    accessibility_required: bool = False
    avoid_tolls: bool = False
    avoid_highways: bool = False


class TripCreateRequest(BaseModel):
    user_email: str
    user_name: str
    origin: str
    destination: str
    start_date: dt.date
    end_date: dt.date
    travel_mode: TravelMode = TravelMode.car
    preferences: Preferences = Field(default_factory=Preferences)
    constraints: Constraints = Field(default_factory=Constraints)
    intermediate_cities: list[IntermediateCity] = Field(default_factory=list)

    @field_validator("end_date")
    @classmethod
    def validate_dates(cls, value: dt.date, info):
        start_date = info.data.get("start_date")
        if start_date and value < start_date:
            raise ValueError("end_date must be on or after start_date")
        return value


class TripCreateResponse(BaseModel):
    trip_id: str
    user_id: str
    plan: ItineraryPlan


class TripReadResponse(BaseModel):
    trip_id: str
    user_id: str
    origin: str
    destination: str
    start_date: dt.date
    end_date: dt.date
    travel_mode: TravelMode
    preferences: Preferences
    constraints: Constraints
    intermediate_cities: list[IntermediateCity]
    plan: ItineraryPlan


class ConstraintFailureResponse(BaseModel):
    error: str = "constraints_infeasible"
    message: str
    reasons: list[str]
    suggested_relaxations: list[str]
