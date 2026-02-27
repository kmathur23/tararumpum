from __future__ import annotations

import hashlib

import httpx

from app.core.cache import cache_client
from app.core.config import get_settings
from app.services.providers.base import RouteStatus, WeatherTrafficProvider
from app.services.providers.city_lookup import get_city_coords
from app.services.providers.utils import haversine_km


class OpenMeteoWeatherTrafficProvider(WeatherTrafficProvider):
    def __init__(self) -> None:
        self.settings = get_settings()
        self.client = httpx.AsyncClient(timeout=self.settings.external_call_timeout_s)

    async def get_leg_status(self, from_city: str, to_city: str, mode: str) -> RouteStatus:
        o_lat, o_lng = get_city_coords(from_city)
        d_lat, d_lng = get_city_coords(to_city)
        lat = (o_lat + d_lat) / 2.0
        lng = (o_lng + d_lng) / 2.0

        cache_key = f"weather_status:{hashlib.sha1(f'{from_city}:{to_city}'.encode()).hexdigest()}"
        cached = await cache_client.get_json(cache_key)
        if cached:
            return RouteStatus(
                from_city=from_city,
                to_city=to_city,
                eta_drift_minutes=int(cached.get("eta_drift_minutes", 0)),
                weather_risk_level=str(cached.get("weather_risk_level", "low")),
                closure_count=int(cached.get("closure_count", 0)),
                notes=str(cached.get("notes", "")),
            )

        weather_risk = "low"
        rain = 0.0
        wind = 0.0
        try:
            resp = await self.client.get(
                "https://api.open-meteo.com/v1/forecast",
                params={
                    "latitude": lat,
                    "longitude": lng,
                    "current": "rain,wind_speed_10m,weather_code",
                },
            )
            resp.raise_for_status()
            current = (resp.json() or {}).get("current", {})
            rain = float(current.get("rain") or 0.0)
            wind = float(current.get("wind_speed_10m") or 0.0)
            if rain >= 5 or wind >= 40:
                weather_risk = "severe"
            elif rain >= 2 or wind >= 28:
                weather_risk = "high"
            elif rain >= 0.5 or wind >= 20:
                weather_risk = "medium"
        except Exception:
            weather_risk = "medium"

        distance = haversine_km(o_lat, o_lng, d_lat, d_lng)
        base_drift = 6 if mode != "car" else 10
        if distance > 250:
            base_drift += 5
        if weather_risk == "medium":
            base_drift += 6
        elif weather_risk == "high":
            base_drift += 14
        elif weather_risk == "severe":
            base_drift += 25

        payload = {
            "eta_drift_minutes": base_drift,
            "weather_risk_level": weather_risk,
            "closure_count": 1 if weather_risk == "severe" else 0,
            "notes": f"Rain {rain:.1f} mm, Wind {wind:.1f} km/h",
        }
        await cache_client.set_json(cache_key, payload, ttl_s=300)
        return RouteStatus(
            from_city=from_city,
            to_city=to_city,
            eta_drift_minutes=payload["eta_drift_minutes"],
            weather_risk_level=payload["weather_risk_level"],
            closure_count=payload["closure_count"],
            notes=payload["notes"],
        )
