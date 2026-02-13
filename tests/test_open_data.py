import utils.open_data as od


class DummyResponse:
    def __init__(self, payload):
        self._payload = payload

    def raise_for_status(self):
        return None

    def json(self):
        return self._payload


def test_geocode_place_success(monkeypatch):
    def fake_get(url, params=None, headers=None, timeout=None):
        assert "nominatim" in url
        return DummyResponse(
            [
                {
                    "display_name": "Jaipur, Rajasthan, India",
                    "lat": "26.9124",
                    "lon": "75.7873",
                }
            ]
        )

    monkeypatch.setattr(od.requests, "get", fake_get)

    geo = od.geocode_place("Jaipur")
    assert geo is not None
    assert geo["name"].startswith("Jaipur")
    assert geo["lat"] == 26.9124
    assert geo["lon"] == 75.7873


def test_route_between_parses_distance_duration_polyline(monkeypatch):
    def fake_get(url, params=None, headers=None, timeout=None):
        return DummyResponse(
            {
                "routes": [
                    {
                        "distance": 285000,
                        "duration": 18000,
                        "geometry": {
                            "coordinates": [
                                [77.1, 28.6],
                                [76.2, 27.4],
                            ]
                        },
                    }
                ]
            }
        )

    monkeypatch.setattr(od.requests, "get", fake_get)

    out = od.route_between((28.6, 77.1), (27.4, 76.2))
    assert out["distance_km"] == 285.0
    assert out["duration_hr"] == 5.0
    assert out["polyline"] == [(28.6, 77.1), (27.4, 76.2)]


def test_query_pois_along_route_dedupes_and_limits(monkeypatch):
    def fake_post(url, data=None, headers=None, timeout=None):
        return DummyResponse(
            {
                "elements": [
                    {"type": "node", "id": 1, "lat": 10.0, "lon": 20.0, "tags": {"name": "A"}},
                    {"type": "node", "id": 1, "lat": 10.0, "lon": 20.0, "tags": {"name": "A"}},
                    {"type": "way", "id": 2, "center": {"lat": 11.0, "lon": 21.0}, "tags": {"name": "B"}},
                ]
            }
        )

    monkeypatch.setattr(od.requests, "post", fake_post)

    out = od.query_pois_along_route(
        polyline=[(10.0, 20.0), (12.0, 22.0)],
        selector='"amenity"="restaurant"',
        limit=2,
    )

    assert len(out) == 2
    assert out[0]["id"] == "node:1"
    assert out[1]["id"] == "way:2"


def test_query_city_pois_handles_empty(monkeypatch):
    def fake_post(url, data=None, headers=None, timeout=None):
        return DummyResponse({"elements": []})

    monkeypatch.setattr(od.requests, "post", fake_post)

    out = od.query_city_pois(26.9, 75.8, selector='"tourism"="hotel"')
    assert out == []
