from __future__ import annotations

import asyncio
import hashlib
import re
from collections import defaultdict

import httpx

from app.core.cache import cache_client
from app.core.config import get_settings
from app.services.providers.base import EssentialsProvider, PlacesProvider, ProviderPoi
from app.services.providers.city_lookup import get_city_coords
from app.services.providers.utils import bbox_from_geometry, min_distance_to_path_km


_INTEREST_TO_OVERPASS = {
    "culture": [
        "node[\"tourism\"~\"museum|attraction|gallery|viewpoint\"]",
        "node[\"historic\"]",
    ],
    "food": ["node[\"amenity\"~\"restaurant|cafe|fast_food|food_court\"]", "node[\"shop\"=\"bakery\"]"],
    "pilgrimage": ["node[\"amenity\"=\"place_of_worship\"]"],
    "nature": ["node[\"leisure\"~\"park|garden\"]"],
}


class OverpassPlacesEssentialsProvider(PlacesProvider, EssentialsProvider):
    def __init__(self) -> None:
        self.settings = get_settings()
        self.client = httpx.AsyncClient(timeout=self.settings.external_call_timeout_s)
        self._sem = asyncio.Semaphore(2)

    async def _post_overpass(self, query: str) -> dict:
        key = f"overpass:{hashlib.sha1(query.encode()).hexdigest()}"
        cached = await cache_client.get_json(key)
        if cached:
            return cached

        async with self._sem:
            resp = await self.client.post(self.settings.overpass_url, data={"data": query})
        resp.raise_for_status()
        payload = resp.json()
        await cache_client.set_json(key, payload, ttl_s=600)
        return payload

    async def _geocode_city(self, city: str) -> tuple[float, float]:
        key = f"nominatim:{city.lower()}"
        cached = await cache_client.get_json(key)
        if cached:
            return float(cached["lat"]), float(cached["lng"])
        url = "https://nominatim.openstreetmap.org/search"
        try:
            async with self._sem:
                resp = await self.client.get(
                    url,
                    params={"q": city, "format": "json", "limit": 1},
                    headers={"User-Agent": "TripGuardian/1.0"},
                )
            resp.raise_for_status()
            rows = resp.json()
            if rows:
                lat = float(rows[0]["lat"])
                lng = float(rows[0]["lon"])
                await cache_client.set_json(key, {"lat": lat, "lng": lng}, ttl_s=86400)
                return lat, lng
        except Exception:
            pass
        return get_city_coords(city)

    def _poi_from_element(self, city: str, category: str, el: dict) -> ProviderPoi | None:
        phone_re = re.compile(r"[0-9+][0-9\-\s()]{6,}")

        lat = el.get("lat") or (el.get("center") or {}).get("lat")
        lng = el.get("lon") or (el.get("center") or {}).get("lon")
        if lat is None or lng is None:
            return None
        tags = el.get("tags", {})
        name = tags.get("name") or f"{category.title()} place"
        phone_raw = (
            tags.get("phone")
            or tags.get("contact:phone")
            or tags.get("mobile")
            or tags.get("contact:mobile")
            or ""
        )
        phone_match = phone_re.search(str(phone_raw))
        phone = phone_match.group(0).strip() if phone_match else None
        if phone:
            tags["phone"] = phone
        return ProviderPoi(
            provider_id=f"overpass-{el.get('id')}",
            name=name,
            category=category,
            city=city,
            lat=float(lat),
            lng=float(lng),
            score=4.0,
            phone=phone,
            metadata=tags,
        )

    async def search_city_pois(self, city: str, interests: list[str], limit: int = 5) -> list[ProviderPoi]:
        interests = interests or ["culture", "food", "pilgrimage"]
        lat, lng = await self._geocode_city(city)

        selectors: list[str] = []
        for interest in interests:
            selectors.extend(_INTEREST_TO_OVERPASS.get(interest, []))
        if not selectors:
            selectors = _INTEREST_TO_OVERPASS["culture"]

        query_parts = [f"{selector}(around:8000,{lat},{lng});" for selector in selectors]
        query = f"""
            [out:json][timeout:25];
            (
                {''.join(query_parts)}
            );
            out center 100;
        """

        try:
            payload = await self._post_overpass(query)
            elements = payload.get("elements", [])
            rows: list[ProviderPoi] = []
            for idx, el in enumerate(elements):
                tags = el.get("tags", {})
                category = interests[idx % len(interests)]
                if tags.get("amenity") in {"restaurant", "cafe", "fast_food", "food_court"}:
                    category = "food"
                elif tags.get("amenity") == "place_of_worship":
                    category = "pilgrimage"
                elif tags.get("tourism") or tags.get("historic"):
                    category = "culture"
                elif tags.get("leisure") in {"park", "garden"}:
                    category = "nature"
                poi = self._poi_from_element(city, category, el)
                if poi:
                    rows.append(poi)
            if rows:
                return rows[:limit]
        except Exception:
            pass

        return []

    async def search_along_route(
        self,
        from_city: str,
        to_city: str,
        geometry: list[tuple[float, float]],
        detour_km: float,
        limit_per_category: int = 5,
    ) -> list[ProviderPoi]:
        if not geometry:
            return []

        south, west, north, east = bbox_from_geometry(geometry, margin_km=detour_km)
        query = f"""
            [out:json][timeout:25];
            (
                node[\"amenity\"=\"hospital\"]({south},{west},{north},{east});
                node[\"healthcare\"=\"hospital\"]({south},{west},{north},{east});
                node[\"amenity\"=\"clinic\"]({south},{west},{north},{east});
                node[\"healthcare\"=\"clinic\"]({south},{west},{north},{east});
                node[\"shop\"=\"car_repair\"]({south},{west},{north},{east});
                node[\"shop\"=\"motorcycle_repair\"]({south},{west},{north},{east});
                node[\"shop\"=\"tyres\"]({south},{west},{north},{east});
                node[\"amenity\"~\"restaurant|cafe|fast_food|food_court\"]({south},{west},{north},{east});
                node[\"tourism\"=\"hotel\"]({south},{west},{north},{east});
                node[\"tourism\"=\"guest_house\"]({south},{west},{north},{east});
                node[\"tourism\"=\"motel\"]({south},{west},{north},{east});
            );
            out center 250;
        """

        category_limits = defaultdict(int)
        items: list[ProviderPoi] = []
        try:
            payload = await self._post_overpass(query)
        except Exception:
            return []

        for el in payload.get("elements", []):
            tags = el.get("tags", {})
            if tags.get("amenity") in {"hospital", "clinic"} or tags.get("healthcare") in {"hospital", "clinic"}:
                category = "hospital"
            elif tags.get("shop") in {"car_repair", "motorcycle_repair", "tyres"}:
                category = "repair"
            elif tags.get("amenity") in {"restaurant", "cafe", "fast_food", "food_court"}:
                category = "restaurant"
            elif tags.get("tourism") in {"hotel", "guest_house", "motel"}:
                category = "hotel"
            else:
                continue

            if category_limits[category] >= limit_per_category:
                continue

            poi = self._poi_from_element(f"{from_city}-{to_city}", category, el)
            if not poi:
                continue

            distance = min_distance_to_path_km(poi.lat, poi.lng, geometry)
            if distance <= detour_km:
                if category == "restaurant" and "cuisine" in tags:
                    poi.metadata["recommended_dishes"] = [
                        item.strip().title() for item in tags["cuisine"].split(";")[:2]
                    ]
                poi.metadata["distance_from_route_km"] = round(distance, 2)
                items.append(poi)
                category_limits[category] += 1

        return items
