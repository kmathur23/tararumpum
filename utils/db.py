"""Backward-compatible exports for legacy imports.

Use `travel_app.core.db` directly for new code.
"""

from travel_app.core import db as _core

DB_PATH = _core.DB_PATH


def _sync_db_path() -> None:
    _core.DB_PATH = DB_PATH


def get_conn():
    _sync_db_path()
    return _core.get_conn()


def get_wallet_tokens(user_id: int) -> int:
    _sync_db_path()
    return _core.get_wallet_tokens(user_id)


def add_tokens(user_id: int, delta: int) -> int:
    _sync_db_path()
    return _core.add_tokens(user_id, delta)


def save_feedback(user_id: int, trip_ref: str, place_name: str, category: str, rating: int, answers: dict, tokens_awarded: int) -> None:
    _sync_db_path()
    _core.save_feedback(user_id, trip_ref, place_name, category, rating, answers, tokens_awarded)


def has_pro_for_month(user_id: int, month_key: str) -> bool:
    _sync_db_path()
    return _core.has_pro_for_month(user_id, month_key)


def activate_monthly_pro(user_id: int, month_key: str) -> None:
    _sync_db_path()
    _core.activate_monthly_pro(user_id, month_key)


def save_business_listing(
    owner_name: str,
    business_name: str,
    business_type: str,
    city: str,
    contact_info: str,
    is_contact_public: bool,
    price_plan: str,
) -> None:
    _sync_db_path()
    _core.save_business_listing(owner_name, business_name, business_type, city, contact_info, is_contact_public, price_plan)


def list_business_listings(city: str, business_type: str | None = None, limit: int = 20) -> list[dict]:
    _sync_db_path()
    return _core.list_business_listings(city, business_type, limit)


def upsert_reviewer_profile(user_id: int, display_name: str, bio: str, contact_info: str, is_public: bool) -> None:
    _sync_db_path()
    _core.upsert_reviewer_profile(user_id, display_name, bio, contact_info, is_public)


def list_public_reviewers(limit: int = 20) -> list[dict]:
    _sync_db_path()
    return _core.list_public_reviewers(limit)


def save_search_history(user_id: int, source: str, destination: str, start_date: str, days: int) -> None:
    _sync_db_path()
    _core.save_search_history(user_id, source, destination, start_date, days)


def list_recent_searches(user_id: int, limit: int = 3) -> list[dict]:
    _sync_db_path()
    return _core.list_recent_searches(user_id, limit)
