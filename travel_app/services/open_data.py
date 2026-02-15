import math
import os
import json
import time
from typing import Any
from urllib.parse import urlparse

import requests
from requests import RequestException

USER_AGENT = "TaraRumPum/0.1 (open-source-travel-itinerary)"
HEADERS = {"User-Agent": USER_AGENT}
NOMINATIM_URL = os.getenv("NOMINATIM_URL", "https://nominatim.openstreetmap.org/search")
OSRM_URL = os.getenv("OSRM_URL", "https://router.project-osrm.org/route/v1/driving")
OSRM_TRIP_URL = os.getenv("OSRM_TRIP_URL", OSRM_URL.replace("/route/", "/trip/"))
OVERPASS_ENDPOINTS = [
    value.strip()
    for value in os.getenv(
        "OVERPASS_ENDPOINTS",
        (
            "https://overpass-api.de/api/interpreter,"
            "https://overpass.kumi.systems/api/interpreter,"
            "https://overpass.openstreetmap.ru/api/interpreter"
        ),
    ).split(",")
    if value.strip()
]
LOCAL_ONLY_MODE = os.getenv("LOCAL_ONLY_MODE", "0") == "1"
OPEN_DATA_CACHE_TTL_SEC = int(os.getenv("OPEN_DATA_CACHE_TTL_SEC", "1200"))
_OPEN_DATA_CACHE: dict[str, tuple[float, Any]] = {}


def _safe_get(data: dict[str, Any], key: str, default: Any = None) -> Any:
    return data[key] if key in data and data[key] is not None else default


def _is_local_url(url: str) -> bool:
    try:
        hostname = (urlparse(url).hostname or "").strip().lower()
    except Exception:
        return False
    return hostname in {"localhost", "127.0.0.1", "::1"}


def _cache_key(prefix: str, payload: dict[str, Any]) -> str:
    return f"{prefix}:{json.dumps(payload, sort_keys=True, default=str)}"


def _cache_get(key: str) -> Any | None:
    row = _OPEN_DATA_CACHE.get(key)
    if not row:
        return None
    ts, value = row
    if (time.time() - ts) > OPEN_DATA_CACHE_TTL_SEC:
        _OPEN_DATA_CACHE.pop(key, None)
        return None
    return json.loads(json.dumps(value))


def _cache_set(key: str, value: Any) -> None:
    _OPEN_DATA_CACHE[key] = (time.time(), json.loads(json.dumps(value)))


def _post_overpass_with_failover(
    query: str,
    timeout: int = 28,
    retries_per_endpoint: int = 2,
    backoff_seconds: float = 0.6,
) -> dict[str, Any]:
    last_error: Exception | None = None
    endpoints = OVERPASS_ENDPOINTS
    if LOCAL_ONLY_MODE:
        endpoints = [endpoint for endpoint in OVERPASS_ENDPOINTS if _is_local_url(endpoint)]
        if not endpoints:
            return {"elements": [], "error": "LOCAL_ONLY_MODE is enabled but no local Overpass endpoint is configured."}

    for endpoint in endpoints:
        for attempt in range(retries_per_endpoint):
            try:
                response = requests.post(endpoint, data=query, headers=HEADERS, timeout=timeout)
                response.raise_for_status()
                payload = response.json()
                if isinstance(payload, dict):
                    return payload
                raise RuntimeError("Overpass response is not JSON object.")
            except RequestException as exc:
                last_error = exc
                if attempt < retries_per_endpoint - 1:
                    time.sleep(backoff_seconds * (attempt + 1))
            except ValueError as exc:
                last_error = exc
                break

    return {"elements": [], "error": str(last_error) if last_error else "overpass_failed"}


def geocode_place(query: str, country_code: str = "in") -> dict[str, Any] | None:
    if LOCAL_ONLY_MODE and not _is_local_url(NOMINATIM_URL):
        raise RuntimeError("LOCAL_ONLY_MODE is enabled. Configure a local NOMINATIM_URL.")

    key = _cache_key("geocode", {"query": query, "country_code": country_code})
    cached = _cache_get(key)
    if cached is not None:
        return cached

    params = {
        "q": query,
        "format": "jsonv2",
        "limit": 1,
        "countrycodes": country_code,
        "addressdetails": 1,
    }
    response = requests.get(NOMINATIM_URL, params=params, headers=HEADERS, timeout=20)
    response.raise_for_status()
    rows = response.json()
    if not rows:
        return None

    top = rows[0]
    result = {
        "name": _safe_get(top, "display_name", query),
        "lat": float(top["lat"]),
        "lon": float(top["lon"]),
        "raw": top,
    }
    _cache_set(key, result)
    return result


def route_between(
    src: tuple[float, float],
    dst: tuple[float, float],
    via_points: list[tuple[float, float]] | None = None,
    optimize_waypoints: bool = False,
) -> dict[str, Any]:
    return route_with_waypoints(src, dst, via_points=via_points, optimize_waypoints=optimize_waypoints)


def route_with_waypoints(
    src: tuple[float, float],
    dst: tuple[float, float],
    via_points: list[tuple[float, float]] | None = None,
    optimize_waypoints: bool = False,
) -> dict[str, Any]:
    if LOCAL_ONLY_MODE and not _is_local_url(OSRM_URL):
        raise RuntimeError("LOCAL_ONLY_MODE is enabled. Configure a local OSRM_URL.")

    via_points = via_points or []
    points = [src, *via_points, dst]
    if LOCAL_ONLY_MODE and optimize_waypoints and not _is_local_url(OSRM_TRIP_URL):
        optimize_waypoints = False
    cache_key = _cache_key(
        "route",
        {
            "src": src,
            "dst": dst,
            "via_points": via_points,
            "optimize_waypoints": optimize_waypoints,
        },
    )
    cached = _cache_get(cache_key)
    if cached is not None:
        return cached

    if len(points) < 2:
        raise RuntimeError("At least source and destination are required for routing.")

    coord_segment = ";".join([f"{lon},{lat}" for lat, lon in points])
    common_params = {
        "overview": "full",
        "geometries": "geojson",
        "steps": "false",
    }

    if optimize_waypoints and len(via_points) > 1:
        trip_url = f"{OSRM_TRIP_URL}/{coord_segment}"
        trip_params = {
            **common_params,
            "source": "first",
            "destination": "last",
            "roundtrip": "false",
        }
        try:
            response = requests.get(trip_url, params=trip_params, headers=HEADERS, timeout=30)
            response.raise_for_status()
            payload = response.json()
            trips = payload.get("trips", [])
            if trips:
                trip = trips[0]
                coords = trip.get("geometry", {}).get("coordinates", [])
                waypoints = payload.get("waypoints", [])
                waypoint_order = [idx for idx, _ in sorted(enumerate(waypoints), key=lambda row: row[1].get("waypoint_index", 0))]
                result = {
                    "distance_km": trip.get("distance", 0.0) / 1000.0,
                    "duration_hr": trip.get("duration", 0.0) / 3600.0,
                    "polyline": [(point[1], point[0]) for point in coords],
                    "waypoint_order": waypoint_order,
                    "optimization_used": True,
                }
                _cache_set(cache_key, result)
                return result
        except RequestException:
            # Fallback to fixed waypoint order if trip optimization is not available.
            pass

    route_url = f"{OSRM_URL}/{coord_segment}"
    route_params = {**common_params, "alternatives": "false"}
    response = requests.get(route_url, params=route_params, headers=HEADERS, timeout=30)
    response.raise_for_status()

    payload = response.json()
    routes = payload.get("routes", [])
    if not routes:
        raise RuntimeError("No route found between source and destination.")

    route = routes[0]
    coords = route.get("geometry", {}).get("coordinates", [])
    result = {
        "distance_km": route.get("distance", 0.0) / 1000.0,
        "duration_hr": route.get("duration", 0.0) / 3600.0,
        "polyline": [(point[1], point[0]) for point in coords],
        "waypoint_order": list(range(len(points))),
        "optimization_used": False,
    }
    _cache_set(cache_key, result)
    return result


def _sample_route_points(
    polyline: list[tuple[float, float]],
    samples: int = 4,
    include_endpoints: bool = True,
) -> list[tuple[float, float]]:
    if not polyline:
        return []
    if samples <= 0:
        return []
    if len(polyline) == 1:
        return polyline

    if len(polyline) <= samples:
        if include_endpoints:
            return polyline
        if len(polyline) <= 2:
            return []
        return polyline[1:-1]

    sampled = []
    if include_endpoints:
        if samples == 1:
            return [polyline[len(polyline) // 2]]
        indexes = [math.floor(idx * (len(polyline) - 1) / (samples - 1)) for idx in range(samples)]
    else:
        # Interior samples avoid over-fetching near source/destination.
        indexes = [math.floor(idx * (len(polyline) - 1) / (samples + 1)) for idx in range(1, samples + 1)]

    seen = set()
    for point_index in indexes:
        if point_index in seen:
            continue
        seen.add(point_index)
        sampled.append(polyline[point_index])
    return sampled


def _build_overpass_query(centers: list[tuple[float, float]], radius_m: int, selector: str) -> str:
    clauses = []
    for lat, lon in centers:
        clauses.append(f"node(around:{radius_m},{lat},{lon})[{selector}];")
        clauses.append(f"way(around:{radius_m},{lat},{lon})[{selector}];")

    return f"[out:json][timeout:20];({''.join(clauses)});out center 40;"


def _parse_elements(elements: list[dict[str, Any]], limit: int) -> list[dict[str, Any]]:
    rows: list[dict[str, Any]] = []
    seen = set()

    for el in elements:
        osm_id = f"{el.get('type')}:{el.get('id')}"
        if osm_id in seen:
            continue
        seen.add(osm_id)

        lat = el.get("lat") or _safe_get(el.get("center", {}), "lat")
        lon = el.get("lon") or _safe_get(el.get("center", {}), "lon")
        if lat is None or lon is None:
            continue

        tags = el.get("tags", {})
        rows.append(
            {
                "id": osm_id,
                "name": tags.get("name", "Unnamed place"),
                "lat": float(lat),
                "lon": float(lon),
                "tags": tags,
            }
        )
        if len(rows) >= limit:
            break

    return rows


def query_pois_along_route(
    polyline: list[tuple[float, float]],
    selector: str,
    radius_m: int = 3500,
    route_samples: int = 4,
    limit: int = 12,
    include_endpoints: bool = False,
) -> list[dict[str, Any]]:
    centers = _sample_route_points(polyline, samples=route_samples, include_endpoints=include_endpoints)
    if not centers:
        centers = _sample_route_points(polyline, samples=route_samples, include_endpoints=True)
    if not centers:
        return []

    key = _cache_key(
        "route_pois",
        {
            "centers": centers,
            "selector": selector,
            "radius_m": radius_m,
            "limit": limit,
        },
    )
    cached = _cache_get(key)
    if cached is not None:
        return cached

    query = _build_overpass_query(centers, radius_m=radius_m, selector=selector)
    data = _post_overpass_with_failover(query)
    result = _parse_elements(data.get("elements", []), limit=limit)
    _cache_set(key, result)
    return result


def query_city_pois(lat: float, lon: float, selector: str, radius_m: int = 9000, limit: int = 15) -> list[dict[str, Any]]:
    key = _cache_key(
        "city_pois",
        {
            "lat": round(float(lat), 5),
            "lon": round(float(lon), 5),
            "selector": selector,
            "radius_m": radius_m,
            "limit": limit,
        },
    )
    cached = _cache_get(key)
    if cached is not None:
        return cached

    query = _build_overpass_query([(lat, lon)], radius_m=radius_m, selector=selector)
    data = _post_overpass_with_failover(query)
    result = _parse_elements(data.get("elements", []), limit=limit)
    _cache_set(key, result)
    return result
