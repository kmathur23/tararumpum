from __future__ import annotations

import asyncio
import hashlib
from typing import Any

import httpx
import polyline

from app.core.cache import cache_client
from app.core.config import get_settings
from app.services.providers.base import RouteResult, RoutingProvider
from app.services.providers.utils import haversine_km


_FALLBACK_CITY_COORDS = {
    "bengaluru": (12.9716, 77.5946),
    "bangalore": (12.9716, 77.5946),
    "mysore": (12.2958, 76.6394),
    "mumbai": (19.0760, 72.8777),
    "pune": (18.5204, 73.8567),
    "delhi": (28.6139, 77.2090),
    "jaipur": (26.9124, 75.7873),
    "chennai": (13.0827, 80.2707),
    "hyderabad": (17.3850, 78.4867),
    "kolkata": (22.5726, 88.3639),
    "goa": (15.2993, 74.1240),
}


class MapboxRoutingProvider(RoutingProvider):
    def __init__(self) -> None:
        self.settings = get_settings()
        self._client = httpx.AsyncClient(timeout=self.settings.external_call_timeout_s)
        self._semaphore = asyncio.Semaphore(4)

    async def _rate_limited_get(self, url: str, params: dict[str, Any]) -> httpx.Response:
        async with self._semaphore:
            return await self._client.get(url, params=params)

    async def _geocode(self, place: str) -> tuple[float, float]:
        key = f"geo:{hashlib.sha1(place.lower().encode()).hexdigest()}"
        cached = await cache_client.get_json(key)
        if cached:
            return cached["lat"], cached["lng"]

        token = self.settings.mapbox_token
        if token:
            url = f"{self.settings.mapbox_geocoding_url}/{place}.json"
            resp = await self._rate_limited_get(
                url,
                {
                    "access_token": token,
                    "limit": 1,
                    "types": "place,locality,district,address",
                },
            )
            resp.raise_for_status()
            data = resp.json()
            features = data.get("features") or []
            if features:
                center = features[0].get("center", [0, 0])
                lat, lng = float(center[1]), float(center[0])
                await cache_client.set_json(key, {"lat": lat, "lng": lng}, ttl_s=24 * 3600)
                return lat, lng

        latlng = _FALLBACK_CITY_COORDS.get(place.lower())
        if latlng is None:
            raise ValueError(
                f"Could not geocode '{place}'. Set MAPBOX_TOKEN or use a known fallback city name."
            )
        return latlng

    async def get_route(self, origin: str, destination: str, mode: str) -> RouteResult:
        o_lat, o_lng = await self._geocode(origin)
        d_lat, d_lng = await self._geocode(destination)

        cache_key = f"route:{origin}:{destination}:{mode}".lower()
        cached = await cache_client.get_json(cache_key)
        if cached:
            return RouteResult(
                from_city=origin,
                to_city=destination,
                mode=mode,
                distance_km=float(cached["distance_km"]),
                duration_min=int(cached["duration_min"]),
                geometry=[(float(p[0]), float(p[1])) for p in cached["geometry"]],
                polyline=str(cached["polyline"]),
            )

        token = self.settings.mapbox_token
        geometry: list[tuple[float, float]]
        if token:
            profile = "driving"
            url = f"{self.settings.mapbox_directions_url}/{profile}/{o_lng},{o_lat};{d_lng},{d_lat}"
            resp = await self._rate_limited_get(
                url,
                {
                    "alternatives": "false",
                    "geometries": "geojson",
                    "overview": "full",
                    "steps": "false",
                    "access_token": token,
                },
            )
            resp.raise_for_status()
            data = resp.json()
            route = (data.get("routes") or [])[0]
            distance_km = float(route.get("distance", 0.0) / 1000)
            duration_min = int(route.get("duration", 0.0) / 60)
            coordinates = route.get("geometry", {}).get("coordinates", [])
            geometry = [(float(c[1]), float(c[0])) for c in coordinates]
        else:
            distance_km = haversine_km(o_lat, o_lng, d_lat, d_lng) * 1.2
            duration_min = int((distance_km / 60) * 60)
            geometry = [(o_lat, o_lng), (d_lat, d_lng)]

        normalized_mode = mode
        if mode == "train":
            duration_min = max(40, int(duration_min * 0.7))
        elif mode == "flight":
            duration_min = max(80, int((distance_km / 700) * 60 + 75))
            normalized_mode = "flight"

        encoded = polyline.encode(geometry, precision=5)
        payload = {
            "distance_km": distance_km,
            "duration_min": duration_min,
            "geometry": geometry,
            "polyline": encoded,
        }
        await cache_client.set_json(cache_key, payload, ttl_s=1800)

        return RouteResult(
            from_city=origin,
            to_city=destination,
            mode=normalized_mode,
            distance_km=distance_km,
            duration_min=duration_min,
            geometry=geometry,
            polyline=encoded,
        )
