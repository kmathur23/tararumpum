from __future__ import annotations

from abc import ABC, abstractmethod
from dataclasses import dataclass, field


@dataclass
class ProviderPoi:
    provider_id: str
    name: str
    category: str
    city: str
    lat: float
    lng: float
    score: float = 0.0
    phone: str | None = None
    metadata: dict = field(default_factory=dict)


@dataclass
class RouteResult:
    from_city: str
    to_city: str
    mode: str
    distance_km: float
    duration_min: int
    geometry: list[tuple[float, float]]
    polyline: str


@dataclass
class RouteStatus:
    from_city: str
    to_city: str
    eta_drift_minutes: int
    weather_risk_level: str
    closure_count: int = 0
    notes: str = ""


class RoutingProvider(ABC):
    @abstractmethod
    async def get_route(self, origin: str, destination: str, mode: str) -> RouteResult:
        raise NotImplementedError


class PlacesProvider(ABC):
    @abstractmethod
    async def search_city_pois(self, city: str, interests: list[str], limit: int = 5) -> list[ProviderPoi]:
        raise NotImplementedError


class EssentialsProvider(ABC):
    @abstractmethod
    async def search_along_route(
        self,
        from_city: str,
        to_city: str,
        geometry: list[tuple[float, float]],
        detour_km: float,
        limit_per_category: int = 5,
    ) -> list[ProviderPoi]:
        raise NotImplementedError


class WeatherTrafficProvider(ABC):
    @abstractmethod
    async def get_leg_status(self, from_city: str, to_city: str, mode: str) -> RouteStatus:
        raise NotImplementedError
