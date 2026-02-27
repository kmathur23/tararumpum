from __future__ import annotations

import hashlib


CITY_COORDS = {
    "bengaluru": (12.9716, 77.5946),
    "bangalore": (12.9716, 77.5946),
    "mysore": (12.2958, 76.6394),
    "mumbai": (19.0760, 72.8777),
    "pune": (18.5204, 73.8567),
    "delhi": (28.6139, 77.2090),
    "jaipur": (26.9124, 75.7873),
    "chennai": (13.0827, 80.2707),
    "hyderabad": (17.3850, 78.4867),
    "kolkata": (22.5726, 88.3639),
    "goa": (15.2993, 74.1240),
    "kochi": (9.9312, 76.2673),
    "agra": (27.1767, 78.0081),
    "varanasi": (25.3176, 82.9739),
}


def get_city_coords(city: str) -> tuple[float, float]:
    normalized = city.strip().lower()
    if normalized in CITY_COORDS:
        return CITY_COORDS[normalized]

    digest = hashlib.sha1(normalized.encode()).hexdigest()
    lat_seed = int(digest[:8], 16)
    lon_seed = int(digest[8:16], 16)

    lat = 8.0 + (lat_seed % 2400) / 100.0
    lon = 68.0 + (lon_seed % 2900) / 100.0
    return lat, lon
