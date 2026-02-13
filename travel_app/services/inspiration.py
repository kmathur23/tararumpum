from __future__ import annotations

import os
from functools import lru_cache
from urllib.parse import quote, quote_plus

import requests

YOUTUBE_API_URL = "https://www.googleapis.com/youtube/v3/search"
WIKIPEDIA_SUMMARY_URL = "https://en.wikipedia.org/api/rest_v1/page/summary/"
WIKIPEDIA_API_URL = "https://en.wikipedia.org/w/api.php"
WIKIMEDIA_COMMONS_API_URL = "https://commons.wikimedia.org/w/api.php"

TOP_TRAVEL_CREATORS = [
    "Mumbiker Nikhil",
    "Nomadic Indian",
    "Visa2Explore",
    "Yatri Doctor",
    "Travel Junkie",
]


def _valid_name(name: str | None) -> bool:
    if not name:
        return False
    cleaned = name.strip().lower()
    if not cleaned:
        return False
    return cleaned not in {"unnamed", "unnamed place", "unknown", "none", "-"}


@lru_cache(maxsize=256)
def _fetch_wikipedia_summary(query: str) -> dict:
    url = f"{WIKIPEDIA_SUMMARY_URL}{quote(query.replace(' ', '_'))}"
    response = requests.get(url, timeout=15)
    response.raise_for_status()
    return response.json()


@lru_cache(maxsize=256)
def _search_wikipedia_title(query: str) -> str | None:
    params = {
        "action": "query",
        "format": "json",
        "list": "search",
        "srsearch": query,
        "srlimit": 1,
    }
    response = requests.get(WIKIPEDIA_API_URL, params=params, timeout=15)
    response.raise_for_status()
    results = ((response.json().get("query") or {}).get("search") or [])
    if not results:
        return None
    title = results[0].get("title")
    return str(title).strip() if title else None


@lru_cache(maxsize=256)
def _search_wikimedia_image(query: str) -> str | None:
    params = {
        "action": "query",
        "format": "json",
        "generator": "search",
        "gsrsearch": query,
        "gsrlimit": 1,
        "prop": "pageimages",
        "piprop": "thumbnail",
        "pithumbsize": 1000,
    }
    response = requests.get(WIKIMEDIA_COMMONS_API_URL, params=params, timeout=15)
    response.raise_for_status()
    pages = ((response.json().get("query") or {}).get("pages") or {}).values()
    for page in pages:
        thumb = (page.get("thumbnail") or {}).get("source")
        if thumb:
            return str(thumb)
    return None


def _best_time_rule(place_name: str) -> tuple[str, str, set[int]]:
    text = place_name.lower()

    beach_words = ("beach", "coast", "island", "marine")
    hill_words = ("hill", "peak", "valley", "waterfall", "falls", "viewpoint")
    wildlife_words = ("zoo", "wildlife", "sanctuary", "national park")
    heritage_words = ("fort", "palace", "temple", "museum", "monument", "market")

    if any(word in text for word in beach_words):
        return "November to February", "Cooler coastal weather and lower humidity.", {11, 12, 1, 2}
    if any(word in text for word in hill_words):
        return "September to March", "Clearer skies and pleasant day temperatures.", {9, 10, 11, 12, 1, 2, 3}
    if any(word in text for word in wildlife_words):
        return "October to April", "Dry season improves wildlife visibility.", {10, 11, 12, 1, 2, 3, 4}
    if any(word in text for word in heritage_words):
        return "October to March", "Comfortable weather for walking tours.", {10, 11, 12, 1, 2, 3}

    return "October to March", "Generally pleasant period for most Indian destinations.", {10, 11, 12, 1, 2, 3}


def _trip_month_note(month_key: str | None, recommended_months: set[int]) -> str:
    if not month_key or len(month_key) != 7:
        return "Set trip month in preferences to validate seasonal fit."

    try:
        month = int(month_key.split("-")[1])
    except Exception:
        return "Trip month format is invalid."

    if month in recommended_months:
        return "Good match for your selected trip month."
    return "Month mismatch: you may get better weather in the recommended window."


def build_place_cards(destination: str, place_names: list[str], month_key: str, limit: int = 6) -> list[dict]:
    selected: list[str] = []
    seen = set()

    for name in place_names:
        if not _valid_name(name):
            continue
        key = name.strip().lower()
        if key in seen:
            continue
        seen.add(key)
        selected.append(name.strip())
        if len(selected) >= limit:
            break

    if not selected:
        selected = [destination]

    cards = []
    for name in selected:
        best_time, reason, months = _best_time_rule(name)
        month_note = _trip_month_note(month_key, months)

        image_url = None
        source_url = None
        short_desc = ""

        for query in (f"{name}, {destination}", name):
            try:
                payload = _fetch_wikipedia_summary(query)
                image_url = (payload.get("thumbnail") or {}).get("source")
                source_url = ((payload.get("content_urls") or {}).get("desktop") or {}).get("page")
                short_desc = (payload.get("extract") or "").strip()
                if image_url or short_desc:
                    break
            except Exception:
                continue

        # Fallback 1: Wikipedia search -> summary by matched title.
        if not image_url or not short_desc:
            try:
                title = _search_wikipedia_title(f"{name} {destination}")
                if title:
                    payload = _fetch_wikipedia_summary(title)
                    image_url = image_url or (payload.get("thumbnail") or {}).get("source")
                    source_url = source_url or ((payload.get("content_urls") or {}).get("desktop") or {}).get("page")
                    short_desc = short_desc or (payload.get("extract") or "").strip()
            except Exception:
                pass

        # Fallback 2: Wikimedia Commons image search.
        if not image_url:
            for query in (f"{name} {destination} landmark", f"{name} india", destination):
                try:
                    image_url = _search_wikimedia_image(query)
                    if image_url:
                        break
                except Exception:
                    continue

        if not source_url:
            source_url = f"https://en.wikipedia.org/wiki/Special:Search?search={quote_plus(name)}"

        cards.append(
            {
                "place": name,
                "best_time": best_time,
                "best_time_reason": reason,
                "trip_month_note": month_note,
                "image_url": image_url,
                "description": short_desc,
                "source_url": source_url,
            }
        )

    return cards


@lru_cache(maxsize=128)
def _search_videos_with_api(query: str, max_results: int, api_key: str) -> list[dict]:
    params = {
        "part": "snippet",
        "q": query,
        "type": "video",
        "maxResults": max_results,
        "order": "relevance",
        "key": api_key,
    }

    response = requests.get(YOUTUBE_API_URL, params=params, timeout=18)
    response.raise_for_status()

    rows = []
    for item in response.json().get("items", []):
        video_id = ((item.get("id") or {}).get("videoId") or "").strip()
        snippet = item.get("snippet") or {}
        if not video_id:
            continue

        rows.append(
            {
                "title": snippet.get("title") or "YouTube travel video",
                "channel": snippet.get("channelTitle") or "YouTube",
                "published_at": snippet.get("publishedAt") or "",
                "thumbnail": ((snippet.get("thumbnails") or {}).get("high") or {}).get("url"),
                "url": f"https://www.youtube.com/watch?v={video_id}",
                "source": "youtube_api",
            }
        )
    return rows


def _fallback_video_queries(destination: str, interests: list[str], limit: int = 6) -> list[dict]:
    joined_interests = " ".join(interests[:2])
    rows = []
    for creator in TOP_TRAVEL_CREATORS:
        query = f"{destination} travel guide {joined_interests} {creator}".strip()
        rows.append(
            {
                "title": f"{destination} travel guide - {creator}",
                "channel": creator,
                "published_at": "",
                "thumbnail": None,
                "url": f"https://www.youtube.com/results?search_query={quote_plus(query)}",
                "source": "youtube_search",
            }
        )
        if len(rows) >= limit:
            break
    return rows


def build_video_cards(destination: str, interests: list[str], limit: int = 6) -> tuple[list[dict], str]:
    api_key = os.getenv("YOUTUBE_API_KEY", "").strip()
    query = f"{destination} india travel guide {' '.join(interests[:3])}".strip()

    if api_key:
        try:
            rows = _search_videos_with_api(query, limit, api_key)
            if rows:
                return rows, "Showing direct YouTube videos via API."
        except Exception:
            pass

    fallback = _fallback_video_queries(destination, interests, limit=limit)
    note = "YouTube API key not configured. Showing curated search links from popular travel creators."
    return fallback, note
