from __future__ import annotations

import os
from pathlib import Path
import re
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

REQUEST_HEADERS = {
    "User-Agent": "TaraRumPum/1.0 (India Road Trip Copilot; contact: support@example.com)"
}
LOCAL_ONLY_MODE = os.getenv("LOCAL_ONLY_MODE", "0") == "1"
LOCAL_MEDIA_DIR = os.getenv("LOCAL_MEDIA_DIR", "").strip()
LOCAL_VIDEO_EXTS = {".mp4", ".webm", ".mov", ".m4v"}
LOCAL_IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".webp"}


def _valid_name(name: str | None) -> bool:
    if not name:
        return False
    cleaned = name.strip().lower()
    if not cleaned:
        return False
    return cleaned not in {"unnamed", "unnamed place", "unknown", "none", "-"}


def _tokenize(values: list[str]) -> list[str]:
    tokens: list[str] = []
    for value in values:
        for token in re.findall(r"[a-zA-Z0-9]+", value.lower()):
            if len(token) >= 3:
                tokens.append(token)
    return tokens


@lru_cache(maxsize=1)
def _local_media_files() -> tuple[list[Path], list[Path]]:
    if not LOCAL_MEDIA_DIR:
        return [], []
    root = Path(LOCAL_MEDIA_DIR)
    if not root.is_dir():
        return [], []

    videos: list[Path] = []
    images: list[Path] = []
    for path in root.rglob("*"):
        if not path.is_file():
            continue
        ext = path.suffix.lower()
        if ext in LOCAL_VIDEO_EXTS:
            videos.append(path)
        elif ext in LOCAL_IMAGE_EXTS:
            images.append(path)
    return videos, images


def _search_local_videos(destination: str, interests: list[str], topic_hint: str | None, limit: int) -> list[dict]:
    video_files, _ = _local_media_files()
    if not video_files:
        return []

    tokens = _tokenize([destination, *(interests or []), str(topic_hint or "")])
    ranked: list[tuple[int, Path]] = []
    for path in video_files:
        name = path.stem.lower()
        score = sum(1 for token in tokens if token in name)
        ranked.append((score, path))

    ranked.sort(key=lambda row: (row[0], row[1].name.lower()), reverse=True)
    selected = [row[1] for row in ranked if row[0] > 0][:limit]
    if not selected:
        selected = [row[1] for row in ranked[:limit]]

    out: list[dict] = []
    for path in selected:
        out.append(
            {
                "title": path.stem.replace("_", " ").replace("-", " ").strip().title() or "Local travel video",
                "channel": "Local media library",
                "published_at": "",
                "thumbnail": None,
                "url": str(path.resolve()),
                "source": "local_file",
            }
        )
    return out


def _search_local_image(place: str, destination: str) -> str | None:
    _, image_files = _local_media_files()
    if not image_files:
        return None

    tokens = _tokenize([place, destination])
    best_path: Path | None = None
    best_score = -1
    for path in image_files:
        name = path.stem.lower()
        score = sum(1 for token in tokens if token in name)
        if score > best_score:
            best_score = score
            best_path = path
    if best_path is None:
        return None
    return str(best_path.resolve())


@lru_cache(maxsize=256)
def _fetch_wikipedia_summary(query: str) -> dict:
    url = f"{WIKIPEDIA_SUMMARY_URL}{quote(query.replace(' ', '_'))}"
    response = requests.get(url, headers=REQUEST_HEADERS, timeout=15)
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
    response = requests.get(WIKIPEDIA_API_URL, params=params, headers=REQUEST_HEADERS, timeout=15)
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
    response = requests.get(WIKIMEDIA_COMMONS_API_URL, params=params, headers=REQUEST_HEADERS, timeout=15)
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

    if LOCAL_ONLY_MODE:
        cards: list[dict] = []
        for name in selected:
            best_time, reason, months = _best_time_rule(name)
            month_note = _trip_month_note(month_key, months)
            cards.append(
                {
                    "place": name,
                    "best_time": best_time,
                    "best_time_reason": reason,
                    "trip_month_note": month_note,
                    "image_url": _search_local_image(name, destination),
                    "description": f"Local-only mode: recommendation generated from local rules for {name}.",
                    "source_url": "",
                }
            )
        return cards

    destination_image = None
    destination_source = None
    destination_desc = ""
    try:
        destination_payload = _fetch_wikipedia_summary(destination)
        destination_image = (destination_payload.get("thumbnail") or {}).get("source")
        destination_source = ((destination_payload.get("content_urls") or {}).get("desktop") or {}).get("page")
        destination_desc = (destination_payload.get("extract") or "").strip()
    except Exception:
        pass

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

        if not image_url:
            image_url = destination_image
        if not short_desc:
            short_desc = destination_desc

        if not source_url:
            source_url = destination_source or f"https://en.wikipedia.org/wiki/Special:Search?search={quote_plus(name)}"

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

    response = requests.get(YOUTUBE_API_URL, params=params, headers=REQUEST_HEADERS, timeout=18)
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


@lru_cache(maxsize=256)
def _fetch_youtube_oembed(video_url: str) -> dict:
    response = requests.get(
        "https://www.youtube.com/oembed",
        params={"url": video_url, "format": "json"},
        headers=REQUEST_HEADERS,
        timeout=12,
    )
    response.raise_for_status()
    return response.json()


@lru_cache(maxsize=128)
def _search_videos_from_web(query: str, max_results: int) -> list[dict]:
    response = requests.get(
        "https://www.youtube.com/results",
        params={"search_query": query},
        headers=REQUEST_HEADERS,
        timeout=18,
    )
    response.raise_for_status()
    html = response.text

    ids = re.findall(r'"videoId":"([a-zA-Z0-9_-]{11})"', html)
    unique_ids: list[str] = []
    seen = set()
    for video_id in ids:
        if video_id in seen:
            continue
        seen.add(video_id)
        unique_ids.append(video_id)
        if len(unique_ids) >= max_results:
            break

    rows: list[dict] = []
    for video_id in unique_ids:
        url = f"https://www.youtube.com/watch?v={video_id}"
        title = "YouTube travel video"
        channel = "YouTube"
        thumbnail = f"https://i.ytimg.com/vi/{video_id}/hqdefault.jpg"

        try:
            oembed = _fetch_youtube_oembed(url)
            title = str(oembed.get("title") or title)
            channel = str(oembed.get("author_name") or channel)
            thumbnail = str(oembed.get("thumbnail_url") or thumbnail)
        except Exception:
            pass

        rows.append(
            {
                "title": title,
                "channel": channel,
                "published_at": "",
                "thumbnail": thumbnail,
                "url": url,
                "source": "youtube_web",
            }
        )
    return rows


def _fallback_video_queries(destination: str, interests: list[str], topic_hint: str | None = None, limit: int = 6) -> list[dict]:
    joined_interests = " ".join(interests[:2])
    topic = str(topic_hint or "").strip()
    rows = []
    for creator in TOP_TRAVEL_CREATORS:
        query = f"{destination} travel guide {topic} {joined_interests} {creator}".strip()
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


def build_video_cards(
    destination: str,
    interests: list[str],
    limit: int = 6,
    topic_hint: str | None = None,
) -> tuple[list[dict], str]:
    api_key = os.getenv("YOUTUBE_API_KEY", "").strip()
    topic = str(topic_hint or "").strip()
    query = f"{destination} india travel guide {topic} {' '.join(interests[:3])}".strip()

    if LOCAL_ONLY_MODE:
        local_rows = _search_local_videos(destination, interests, topic_hint=topic_hint, limit=limit)
        if local_rows:
            return local_rows, "Showing local embedded videos from LOCAL_MEDIA_DIR."
        return [], "Local-only mode is enabled. Add local `.mp4` videos to `LOCAL_MEDIA_DIR` for embedding."

    if api_key:
        try:
            rows = _search_videos_with_api(query, limit, api_key)
            if rows:
                return rows, "Showing direct YouTube videos via API."
        except Exception:
            pass

    try:
        rows = _search_videos_from_web(query, limit)
        if rows:
            return rows, "Showing embedded YouTube videos from public search results."
    except Exception:
        pass

    fallback = _fallback_video_queries(destination, interests, topic_hint=topic_hint, limit=limit)
    note = "Could not fetch direct video IDs. Showing curated search links from popular travel creators."
    return fallback, note
