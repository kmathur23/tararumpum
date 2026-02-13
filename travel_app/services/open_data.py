import math
import os
import time
from typing import Any

import requests
from requests import RequestException

USER_AGENT = "TaraRumPum/0.1 (open-source-travel-itinerary)"
HEADERS = {"User-Agent": USER_AGENT}
NOMINATIM_URL = os.getenv("NOMINATIM_URL", "https://nominatim.openstreetmap.org/search")
OSRM_URL = os.getenv("OSRM_URL", "https://router.project-osrm.org/route/v1/driving")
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


def _safe_get(data: dict[str, Any], key: str, default: Any = None) -> Any:
    return data[key] if key in data and data[key] is not None else default


def _post_overpass_with_failover(
    query: str,
    timeout: int = 28,
    retries_per_endpoint: int = 2,
    backoff_seconds: float = 0.6,
) -> dict[str, Any]:
    last_error: Exception | None = None

    for endpoint in OVERPASS_ENDPOINTS:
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
    return {
        "name": _safe_get(top, "display_name", query),
        "lat": float(top["lat"]),
        "lon": float(top["lon"]),
        "raw": top,
    }


def route_between(src: tuple[float, float], dst: tuple[float, float]) -> dict[str, Any]:
    src_lon, src_lat = src[1], src[0]
    dst_lon, dst_lat = dst[1], dst[0]
    url = f"{OSRM_URL}/{src_lon},{src_lat};{dst_lon},{dst_lat}"

    params = {
        "overview": "full",
        "geometries": "geojson",
        "alternatives": "false",
        "steps": "false",
    }
    response = requests.get(url, params=params, headers=HEADERS, timeout=25)
    response.raise_for_status()

    payload = response.json()
    routes = payload.get("routes", [])
    if not routes:
        raise RuntimeError("No route found between source and destination.")

    route = routes[0]
    coords = route.get("geometry", {}).get("coordinates", [])
    lat_lon_polyline = [(point[1], point[0]) for point in coords]
    return {
        "distance_km": route.get("distance", 0.0) / 1000.0,
        "duration_hr": route.get("duration", 0.0) / 3600.0,
        "polyline": lat_lon_polyline,
    }


def _sample_route_points(polyline: list[tuple[float, float]], samples: int = 4) -> list[tuple[float, float]]:
    if not polyline:
        return []
    if len(polyline) <= samples:
        return polyline

    sampled = []
    for idx in range(samples):
        point_index = math.floor(idx * (len(polyline) - 1) / (samples - 1))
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
) -> list[dict[str, Any]]:
    centers = _sample_route_points(polyline, samples=route_samples)
    if not centers:
        return []

    query = _build_overpass_query(centers, radius_m=radius_m, selector=selector)
    data = _post_overpass_with_failover(query)
    return _parse_elements(data.get("elements", []), limit=limit)


def query_city_pois(lat: float, lon: float, selector: str, radius_m: int = 9000, limit: int = 15) -> list[dict[str, Any]]:
    query = _build_overpass_query([(lat, lon)], radius_m=radius_m, selector=selector)
    data = _post_overpass_with_failover(query)
    return _parse_elements(data.get("elements", []), limit=limit)
