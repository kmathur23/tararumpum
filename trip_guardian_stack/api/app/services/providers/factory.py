from __future__ import annotations

from app.core.config import get_settings
from app.services.providers.base import EssentialsProvider, PlacesProvider, RoutingProvider, WeatherTrafficProvider
from app.services.providers.mapbox_routing import MapboxRoutingProvider
from app.services.providers.mock_providers import MockEssentialsProvider, MockPlacesProvider, MockWeatherTrafficProvider
from app.services.providers.overpass_provider import OverpassPlacesEssentialsProvider
from app.services.providers.weather_traffic import OpenMeteoWeatherTrafficProvider


def get_routing_provider() -> RoutingProvider:
    return MapboxRoutingProvider()


def get_places_provider() -> PlacesProvider:
    settings = get_settings()
    if settings.places_provider.lower() == "overpass":
        return OverpassPlacesEssentialsProvider()
    return MockPlacesProvider()


def get_essentials_provider() -> EssentialsProvider:
    settings = get_settings()
    if settings.essentials_provider.lower() == "overpass":
        return OverpassPlacesEssentialsProvider()
    return MockEssentialsProvider()


def get_weather_traffic_provider() -> WeatherTrafficProvider:
    settings = get_settings()
    if settings.weather_traffic_provider.lower() == "openmeteo":
        return OpenMeteoWeatherTrafficProvider()
    return MockWeatherTrafficProvider()
