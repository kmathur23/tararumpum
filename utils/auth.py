"""Backward-compatible exports for legacy imports.

Use `travel_app.core.auth` directly for new code.
"""

from travel_app.core import auth as _core_auth
import utils.db as _legacy_db


def register_user(full_name: str, email: str, password: str) -> tuple[bool, str]:
    _legacy_db._sync_db_path()
    return _core_auth.register_user(full_name, email, password)


def verify_login(email: str, password: str) -> tuple[bool, str, dict | None]:
    _legacy_db._sync_db_path()
    return _core_auth.verify_login(email, password)
