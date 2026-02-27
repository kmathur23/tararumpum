import pytest

from app.services.providers.mock_providers import MockWeatherTrafficProvider


@pytest.mark.asyncio
async def test_mock_weather_traffic_provider_returns_route_status():
    provider = MockWeatherTrafficProvider()
    status = await provider.get_leg_status("Bengaluru", "Mysore", "car")

    assert status.from_city == "Bengaluru"
    assert status.to_city == "Mysore"
    assert status.eta_drift_minutes >= 0
    assert status.weather_risk_level in {"low", "medium", "high"}
