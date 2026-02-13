"""Backward-compatible exports for legacy imports.

Use `travel_app.services.itinerary` directly for new code.
"""

from travel_app.services import itinerary as _core


# Export helpers for tests that monkeypatch module-level symbols.
geocode_place = _core.geocode_place
route_between = _core.route_between
query_city_pois = _core.query_city_pois
query_pois_along_route = _core.query_pois_along_route


def generate_itinerary(payload: dict):
    # Rebind core dependencies from shim namespace so monkeypatching this module still works.
    _core.geocode_place = geocode_place
    _core.route_between = route_between
    _core.query_city_pois = query_city_pois
    _core.query_pois_along_route = query_pois_along_route
    return _core.generate_itinerary(payload)
