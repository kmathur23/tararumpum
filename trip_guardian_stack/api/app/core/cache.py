import asyncio
import json
import time
from dataclasses import dataclass

import redis.asyncio as redis

from app.core.config import get_settings


@dataclass
class _MemoryItem:
    value: str
    expires_at: float


class CacheClient:
    def __init__(self) -> None:
        self._settings = get_settings()
        self._redis: redis.Redis | None = None
        self._memory: dict[str, _MemoryItem] = {}
        self._lock = asyncio.Lock()

    async def _get_redis(self) -> redis.Redis | None:
        if self._redis is not None:
            return self._redis
        try:
            self._redis = redis.from_url(self._settings.redis_url, decode_responses=True)
            await self._redis.ping()
            return self._redis
        except Exception:
            self._redis = None
            return None

    async def get_json(self, key: str) -> dict | list | None:
        client = await self._get_redis()
        if client is not None:
            payload = await client.get(key)
            return json.loads(payload) if payload else None
        async with self._lock:
            item = self._memory.get(key)
            if not item or item.expires_at < time.time():
                self._memory.pop(key, None)
                return None
            return json.loads(item.value)

    async def set_json(self, key: str, value: dict | list, ttl_s: int = 300) -> None:
        client = await self._get_redis()
        payload = json.dumps(value)
        if client is not None:
            await client.setex(key, ttl_s, payload)
            return
        async with self._lock:
            self._memory[key] = _MemoryItem(value=payload, expires_at=time.time() + ttl_s)


cache_client = CacheClient()
