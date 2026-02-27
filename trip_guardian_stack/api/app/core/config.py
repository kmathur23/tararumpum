from functools import lru_cache
from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    app_name: str = "Trip Guardian API"
    env: str = "dev"
    debug: bool = True

    database_url: str = Field(
        default="sqlite+aiosqlite:///./trip_guardian.db",
        alias="DATABASE_URL",
    )
    redis_url: str = Field(default="redis://redis:6379/0", alias="REDIS_URL")

    mapbox_token: str | None = Field(default=None, alias="MAPBOX_TOKEN")
    mapbox_directions_url: str = Field(
        default="https://api.mapbox.com/directions/v5/mapbox",
        alias="MAPBOX_DIRECTIONS_URL",
    )
    mapbox_geocoding_url: str = Field(
        default="https://api.mapbox.com/geocoding/v5/mapbox.places",
        alias="MAPBOX_GEOCODING_URL",
    )

    places_provider: str = Field(default="mock", alias="PLACES_PROVIDER")
    essentials_provider: str = Field(default="mock", alias="ESSENTIALS_PROVIDER")
    weather_traffic_provider: str = Field(default="mock", alias="WEATHER_TRAFFIC_PROVIDER")

    overpass_url: str = Field(
        default="https://overpass-api.de/api/interpreter",
        alias="OVERPASS_URL",
    )

    llm_enabled: bool = Field(default=False, alias="LLM_ENABLED")
    llm_base_url: str = Field(default="http://localhost:11434", alias="LLM_BASE_URL")
    llm_model: str = Field(default="llama3.2:1b", alias="LLM_MODEL")
    llm_backend: str = Field(default="ollama", alias="LLM_BACKEND")
    llm_timeout_s: int = Field(default=18, alias="LLM_TIMEOUT_S")
    lora_enabled: bool = Field(default=False, alias="LORA_ENABLED")
    lora_adapter_path: str | None = Field(default=None, alias="LORA_ADAPTER_PATH")
    lora_base_model: str | None = Field(default=None, alias="LORA_BASE_MODEL")

    rag_enabled: bool = Field(default=True, alias="RAG_ENABLED")
    rag_data_file: str = Field(default="app/data/india_knowledge.jsonl", alias="RAG_DATA_FILE")
    rag_route_top_k: int = Field(default=8, alias="RAG_ROUTE_TOP_K")
    rag_stop_top_k: int = Field(default=2, alias="RAG_STOP_TOP_K")
    rag_max_stop_facts: int = Field(default=2, alias="RAG_MAX_STOP_FACTS")

    essentials_detour_km: float = Field(default=8.0, alias="ESSENTIALS_DETOUR_KM")
    external_call_timeout_s: int = Field(default=12, alias="EXTERNAL_CALL_TIMEOUT_S")
    guardian_delay_threshold_min: int = Field(default=15, alias="GUARDIAN_DELAY_THRESHOLD_MIN")

    default_daily_start: str = Field(default="08:00", alias="DEFAULT_DAILY_START")
    default_daily_end: str = Field(default="20:00", alias="DEFAULT_DAILY_END")

    token_feedback_reward: int = Field(default=20, alias="TOKEN_FEEDBACK_REWARD")
    token_redeem_cost: int = Field(default=100, alias="TOKEN_REDEEM_COST")
    premium_trial_days: int = Field(default=30, alias="PREMIUM_TRIAL_DAYS")

    cors_origins: str = Field(default="*", alias="CORS_ORIGINS")

    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()
