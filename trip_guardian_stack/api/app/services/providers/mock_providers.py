from __future__ import annotations

import hashlib

from app.services.providers.base import (
    EssentialsProvider,
    PlacesProvider,
    ProviderPoi,
    RouteStatus,
    WeatherTrafficProvider,
)
from app.services.providers.city_lookup import get_city_coords
from app.services.providers.utils import min_distance_to_path_km


_DISHES = [
    "Masala Dosa",
    "Idli Vada",
    "Biryani",
    "Thali",
    "Kebabs",
    "Filter Coffee",
]


class MockPlacesProvider(PlacesProvider):
    async def search_city_pois(self, city: str, interests: list[str], limit: int = 5) -> list[ProviderPoi]:
        lat, lng = get_city_coords(city)
        interests = interests or ["culture", "food", "pilgrimage"]
        items: list[ProviderPoi] = []

        for idx in range(limit):
            interest = interests[idx % len(interests)]
            jitter = (idx + 1) * 0.01
            poi_name = f"{city.title()} {interest.title()} Spot {idx + 1}"
            poi_id = hashlib.sha1(f"{city}:{interest}:{idx}".encode()).hexdigest()[:12]
            metadata = {}
            if interest == "food":
                metadata["recommended_dishes"] = _DISHES[idx % len(_DISHES) : (idx % len(_DISHES)) + 2]
            items.append(
                ProviderPoi(
                    provider_id=f"mock-{poi_id}",
                    name=poi_name,
                    category=interest,
                    city=city,
                    lat=lat + jitter,
                    lng=lng + jitter,
                    score=4.2 - (idx * 0.15),
                    metadata=metadata,
                )
            )
        return items


class MockEssentialsProvider(EssentialsProvider):
    async def search_along_route(
        self,
        from_city: str,
        to_city: str,
        geometry: list[tuple[float, float]],
        detour_km: float,
        limit_per_category: int = 5,
    ) -> list[ProviderPoi]:
        categories = ["hospital", "repair", "restaurant", "hotel"]
        items: list[ProviderPoi] = []

        if not geometry:
            return items

        sampled = geometry[:: max(1, len(geometry) // (len(categories) * limit_per_category))]
        if not sampled:
            sampled = geometry

        for c_idx, category in enumerate(categories):
            for idx in range(limit_per_category):
                point = sampled[(c_idx + idx) % len(sampled)]
                lat, lng = point
                poi_id = hashlib.sha1(f"{from_city}:{to_city}:{category}:{idx}".encode()).hexdigest()[:12]
                meta = {}
                if category == "restaurant":
                    meta["recommended_dishes"] = _DISHES[idx % len(_DISHES) : (idx % len(_DISHES)) + 2]
                if category == "hospital":
                    meta["phone"] = f"+91-80-5550{idx:03d}"
                distance = min_distance_to_path_km(lat, lng, geometry)
                if distance <= detour_km + 0.2:
                    items.append(
                        ProviderPoi(
                            provider_id=f"mock-{poi_id}",
                            name=f"{category.title()} Stop {idx + 1}",
                            category=category,
                            city=from_city if idx % 2 == 0 else to_city,
                            lat=lat,
                            lng=lng,
                            score=4.0 - idx * 0.1,
                            phone=meta.get("phone"),
                            metadata=meta,
                        )
                    )

        return items


class MockWeatherTrafficProvider(WeatherTrafficProvider):
    async def get_leg_status(self, from_city: str, to_city: str, mode: str) -> RouteStatus:
        seed = int(hashlib.sha1(f"{from_city}:{to_city}:{mode}".encode()).hexdigest()[:6], 16)
        drift = seed % 24
        weather_risk = "low"
        if seed % 9 == 0:
            weather_risk = "high"
        elif seed % 5 == 0:
            weather_risk = "medium"
        closures = 1 if seed % 13 == 0 else 0
        return RouteStatus(
            from_city=from_city,
            to_city=to_city,
            eta_drift_minutes=drift,
            weather_risk_level=weather_risk,
            closure_count=closures,
            notes="Mock status for local development",
        )
