from __future__ import annotations

import math


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371.0
    p1 = math.radians(lat1)
    p2 = math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)

    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    c = 2 * math.atan2(math.sqrt(a), math.sqrt(1 - a))
    return r * c


def min_distance_to_path_km(lat: float, lon: float, geometry: list[tuple[float, float]]) -> float:
    if not geometry:
        return float("inf")
    return min(haversine_km(lat, lon, p_lat, p_lon) for p_lat, p_lon in geometry)


def bbox_from_geometry(geometry: list[tuple[float, float]], margin_km: float) -> tuple[float, float, float, float]:
    if not geometry:
        return (0.0, 0.0, 0.0, 0.0)
    lats = [p[0] for p in geometry]
    lons = [p[1] for p in geometry]
    # ~111km per degree latitude
    margin_lat = margin_km / 111.0
    # longitude conversion based on average latitude
    avg_lat = sum(lats) / len(lats)
    margin_lon = margin_km / max(1.0, 111.0 * math.cos(math.radians(avg_lat)))
    return (
        min(lats) - margin_lat,
        min(lons) - margin_lon,
        max(lats) + margin_lat,
        max(lons) + margin_lon,
    )
