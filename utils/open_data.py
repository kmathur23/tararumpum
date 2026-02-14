"""Backward-compatible exports for legacy imports.

Use `travel_app.services.open_data` directly for new code.
"""

from travel_app.services import open_data as _core

requests = _core.requests


def geocode_place(query: str, country_code: str = "in"):
    return _core.geocode_place(query, country_code)


def route_between(
    src: tuple[float, float],
    dst: tuple[float, float],
    via_points: list[tuple[float, float]] | None = None,
    optimize_waypoints: bool = False,
):
    return _core.route_between(src, dst, via_points=via_points, optimize_waypoints=optimize_waypoints)


def query_pois_along_route(
    polyline: list[tuple[float, float]],
    selector: str,
    radius_m: int = 3500,
    route_samples: int = 4,
    limit: int = 12,
    include_endpoints: bool = False,
):
    return _core.query_pois_along_route(polyline, selector, radius_m, route_samples, limit, include_endpoints)


def query_city_pois(lat: float, lon: float, selector: str, radius_m: int = 9000, limit: int = 15):
    return _core.query_city_pois(lat, lon, selector, radius_m, limit)
