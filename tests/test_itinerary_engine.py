import utils.itinerary_engine as eng


def _mock_geo(city: str):
    if city.lower() == "delhi":
        return {"name": "Delhi", "lat": 28.6139, "lon": 77.2090, "raw": {}}
    if city.lower() == "jaipur":
        return {"name": "Jaipur", "lat": 26.9124, "lon": 75.7873, "raw": {}}
    return None


def test_generate_itinerary_balanced(monkeypatch):
    monkeypatch.setattr(eng, "geocode_place", lambda x: _mock_geo(x))
    monkeypatch.setattr(
        eng,
        "route_between",
        lambda src, dst: {
            "distance_km": 280.2,
            "duration_hr": 5.4,
            "polyline": [(28.6139, 77.2090), (26.9124, 75.7873)],
        },
    )
    monkeypatch.setattr(
        eng,
        "query_city_pois",
        lambda lat, lon, selector, radius_m, limit: [
            {"name": "Amber Fort", "lat": lat, "lon": lon, "tags": {}},
            {"name": "City Palace", "lat": lat, "lon": lon, "tags": {}},
        ],
    )
    monkeypatch.setattr(
        eng,
        "query_pois_along_route",
        lambda polyline, selector, radius_m, route_samples, limit: [
            {"name": "Sample Stop", "lat": 27.2, "lon": 76.5, "tags": {}}
        ],
    )

    payload = {
        "source": "Delhi",
        "destination": "Jaipur",
        "start_date": "2026-01-10",
        "days": 3,
        "pace": "Balanced",
    }
    plan = eng.generate_itinerary(payload)

    assert plan["summary"]["route_overview"] == "Delhi to Jaipur"
    assert plan["summary"]["pace"] == "balanced"
    assert plan["summary"]["trip_month"] == "2026-01"
    assert len(plan["day_plan"]) == 3
    assert "food" in plan["stops_between"]
    assert "hospitals" in plan["stops_between"]
    assert "repair_shops" in plan["stops_between"]


def test_generate_itinerary_relaxed_transport(monkeypatch):
    monkeypatch.setattr(eng, "geocode_place", lambda x: _mock_geo(x))
    monkeypatch.setattr(
        eng,
        "route_between",
        lambda src, dst: {
            "distance_km": 120.0,
            "duration_hr": 3.0,
            "polyline": [(1.0, 1.0), (2.0, 2.0)],
        },
    )
    monkeypatch.setattr(eng, "query_city_pois", lambda *args, **kwargs: [])
    monkeypatch.setattr(eng, "query_pois_along_route", lambda *args, **kwargs: [])

    plan = eng.generate_itinerary(
        {
            "source": "Delhi",
            "destination": "Jaipur",
            "days": 1,
            "pace": "Relaxed",
        }
    )

    assert plan["summary"]["best_transport_mode"].startswith("Car or train")
    assert plan["day_plan"][0]["notes"][0].startswith("Keep buffer time")


def test_generate_itinerary_geocode_failure(monkeypatch):
    monkeypatch.setattr(eng, "geocode_place", lambda x: None)

    try:
        eng.generate_itinerary({"source": "X", "destination": "Y", "days": 2, "pace": "Balanced"})
        assert False, "Expected RuntimeError"
    except RuntimeError as exc:
        assert "Could not geocode" in str(exc)
