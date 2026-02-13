import hashlib
import hmac
import os

from travel_app.core.db import get_conn, utc_now_iso

PBKDF2_ITERS = 210_000


def _hash_password(password: str, salt: bytes) -> bytes:
    return hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, PBKDF2_ITERS)


def register_user(full_name: str, email: str, password: str) -> tuple[bool, str]:
    email = email.strip().lower()
    if len(password) < 8:
        return False, "Password must be at least 8 characters."

    salt = os.urandom(16)
    password_hash = _hash_password(password, salt)

    try:
        conn = get_conn()
        conn.execute(
            "INSERT INTO users(full_name, email, password_hash, salt, created_at) VALUES(?,?,?,?,?)",
            (full_name.strip(), email, password_hash, salt, utc_now_iso()),
        )
        conn.commit()
        return True, "Registration successful."
    except Exception as exc:
        message = str(exc)
        if "UNIQUE constraint failed: users.email" in message:
            return False, "Email already registered. Please login."
        return False, f"Registration failed: {message}"


def verify_login(email: str, password: str) -> tuple[bool, str, dict | None]:
    email = email.strip().lower()
    conn = get_conn()
    row = conn.execute(
        "SELECT id, full_name, email, password_hash, salt FROM users WHERE email=?",
        (email,),
    ).fetchone()

    if not row:
        return False, "No such user. Please register.", None

    computed_hash = _hash_password(password, row["salt"])
    if not hmac.compare_digest(row["password_hash"], computed_hash):
        return False, "Invalid password.", None

    return True, "Login successful.", {"id": row["id"], "full_name": row["full_name"], "email": row["email"]}
