import json
import sqlite3
from datetime import datetime, timezone
from pathlib import Path

DB_PATH = Path(__file__).resolve().parents[2] / "users.db"


def get_conn() -> sqlite3.Connection:
    DB_PATH.parent.mkdir(parents=True, exist_ok=True)
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row

    conn.execute(
        """
        CREATE TABLE IF NOT EXISTS users (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            full_name TEXT NOT NULL,
            email TEXT NOT NULL UNIQUE,
            password_hash BLOB NOT NULL,
            salt BLOB NOT NULL,
            created_at TEXT NOT NULL
        );
        """
    )
    conn.execute(
        """
        CREATE TABLE IF NOT EXISTS subscriptions (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            user_id INTEGER NOT NULL,
            month_key TEXT NOT NULL,
            tier TEXT NOT NULL,
            active INTEGER NOT NULL DEFAULT 1,
            created_at TEXT NOT NULL,
            UNIQUE(user_id, month_key),
            FOREIGN KEY(user_id) REFERENCES users(id)
        );
        """
    )
    conn.execute(
        """
        CREATE TABLE IF NOT EXISTS wallet (
            user_id INTEGER PRIMARY KEY,
            tokens INTEGER NOT NULL DEFAULT 0,
            updated_at TEXT NOT NULL,
            FOREIGN KEY(user_id) REFERENCES users(id)
        );
        """
    )
    conn.execute(
        """
        CREATE TABLE IF NOT EXISTS feedback (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            user_id INTEGER NOT NULL,
            trip_ref TEXT,
            place_name TEXT NOT NULL,
            category TEXT NOT NULL,
            rating INTEGER NOT NULL,
            answers_json TEXT NOT NULL,
            tokens_awarded INTEGER NOT NULL DEFAULT 0,
            created_at TEXT NOT NULL,
            FOREIGN KEY(user_id) REFERENCES users(id)
        );
        """
    )
    conn.execute(
        """
        CREATE TABLE IF NOT EXISTS business_listings (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            owner_name TEXT NOT NULL,
            business_name TEXT NOT NULL,
            business_type TEXT NOT NULL,
            city TEXT NOT NULL,
            contact_info TEXT,
            is_contact_public INTEGER NOT NULL DEFAULT 0,
            priority_score INTEGER NOT NULL DEFAULT 0,
            price_plan TEXT NOT NULL DEFAULT 'basic',
            status TEXT NOT NULL DEFAULT 'pending',
            created_at TEXT NOT NULL
        );
        """
    )
    conn.execute(
        """
        CREATE TABLE IF NOT EXISTS reviewer_profiles (
            user_id INTEGER PRIMARY KEY,
            display_name TEXT NOT NULL,
            bio TEXT,
            contact_info TEXT,
            is_public INTEGER NOT NULL DEFAULT 0,
            updated_at TEXT NOT NULL,
            FOREIGN KEY(user_id) REFERENCES users(id)
        );
        """
    )
    conn.execute(
        """
        CREATE TABLE IF NOT EXISTS search_history (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            user_id INTEGER NOT NULL,
            source TEXT NOT NULL,
            destination TEXT NOT NULL,
            start_date TEXT,
            days INTEGER,
            created_at TEXT NOT NULL,
            FOREIGN KEY(user_id) REFERENCES users(id)
        );
        """
    )

    conn.commit()
    return conn


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).isoformat()


def get_wallet_tokens(user_id: int) -> int:
    conn = get_conn()
    row = conn.execute("SELECT tokens FROM wallet WHERE user_id = ?", (user_id,)).fetchone()
    return int(row["tokens"]) if row else 0


def add_tokens(user_id: int, delta: int) -> int:
    current = get_wallet_tokens(user_id)
    updated = max(0, current + delta)
    conn = get_conn()
    conn.execute(
        """
        INSERT INTO wallet(user_id, tokens, updated_at) VALUES(?, ?, ?)
        ON CONFLICT(user_id) DO UPDATE SET tokens=excluded.tokens, updated_at=excluded.updated_at
        """,
        (user_id, updated, utc_now_iso()),
    )
    conn.commit()
    return updated


def save_feedback(
    user_id: int,
    trip_ref: str,
    place_name: str,
    category: str,
    rating: int,
    answers: dict,
    tokens_awarded: int,
) -> None:
    conn = get_conn()
    conn.execute(
        """
        INSERT INTO feedback(
            user_id, trip_ref, place_name, category, rating, answers_json, tokens_awarded, created_at
        ) VALUES(?,?,?,?,?,?,?,?)
        """,
        (
            user_id,
            trip_ref,
            place_name,
            category,
            rating,
            json.dumps(answers, ensure_ascii=False),
            tokens_awarded,
            utc_now_iso(),
        ),
    )
    conn.commit()


def has_pro_for_month(user_id: int, month_key: str) -> bool:
    conn = get_conn()
    row = conn.execute(
        "SELECT 1 FROM subscriptions WHERE user_id=? AND month_key=? AND active=1",
        (user_id, month_key),
    ).fetchone()
    return bool(row)


def activate_monthly_pro(user_id: int, month_key: str) -> None:
    conn = get_conn()
    conn.execute(
        """
        INSERT INTO subscriptions(user_id, month_key, tier, active, created_at)
        VALUES(?, ?, 'pro', 1, ?)
        ON CONFLICT(user_id, month_key) DO UPDATE SET tier='pro', active=1
        """,
        (user_id, month_key, utc_now_iso()),
    )
    conn.commit()


def save_business_listing(
    owner_name: str,
    business_name: str,
    business_type: str,
    city: str,
    contact_info: str,
    is_contact_public: bool,
    price_plan: str,
) -> None:
    priority_score = 30 if price_plan == "priority" else 10
    conn = get_conn()
    conn.execute(
        """
        INSERT INTO business_listings(
            owner_name, business_name, business_type, city, contact_info, is_contact_public,
            priority_score, price_plan, status, created_at
        ) VALUES(?,?,?,?,?,?,?,?,?,?)
        """,
        (
            owner_name,
            business_name,
            business_type,
            city,
            contact_info,
            int(is_contact_public),
            priority_score,
            price_plan,
            "pending",
            utc_now_iso(),
        ),
    )
    conn.commit()


def list_business_listings(city: str, business_type: str | None = None, limit: int = 20) -> list[dict]:
    conn = get_conn()
    if business_type:
        rows = conn.execute(
            """
            SELECT business_name, business_type, city, contact_info, is_contact_public, priority_score, price_plan
            FROM business_listings
            WHERE lower(city)=lower(?) AND business_type=? AND status IN ('pending','approved')
            ORDER BY priority_score DESC, id DESC
            LIMIT ?
            """,
            (city, business_type, limit),
        ).fetchall()
    else:
        rows = conn.execute(
            """
            SELECT business_name, business_type, city, contact_info, is_contact_public, priority_score, price_plan
            FROM business_listings
            WHERE lower(city)=lower(?) AND status IN ('pending','approved')
            ORDER BY priority_score DESC, id DESC
            LIMIT ?
            """,
            (city, limit),
        ).fetchall()
    return [dict(r) for r in rows]


def upsert_reviewer_profile(
    user_id: int,
    display_name: str,
    bio: str,
    contact_info: str,
    is_public: bool,
) -> None:
    conn = get_conn()
    conn.execute(
        """
        INSERT INTO reviewer_profiles(user_id, display_name, bio, contact_info, is_public, updated_at)
        VALUES(?,?,?,?,?,?)
        ON CONFLICT(user_id) DO UPDATE SET
            display_name=excluded.display_name,
            bio=excluded.bio,
            contact_info=excluded.contact_info,
            is_public=excluded.is_public,
            updated_at=excluded.updated_at
        """,
        (user_id, display_name, bio, contact_info, int(is_public), utc_now_iso()),
    )
    conn.commit()


def list_public_reviewers(limit: int = 20) -> list[dict]:
    conn = get_conn()
    rows = conn.execute(
        """
        SELECT rp.display_name, rp.bio, rp.contact_info, u.full_name
        FROM reviewer_profiles rp
        JOIN users u ON rp.user_id = u.id
        WHERE rp.is_public=1
        ORDER BY rp.updated_at DESC
        LIMIT ?
        """,
        (limit,),
    ).fetchall()
    return [dict(r) for r in rows]


def save_search_history(user_id: int, source: str, destination: str, start_date: str, days: int) -> None:
    conn = get_conn()
    conn.execute(
        """
        INSERT INTO search_history(user_id, source, destination, start_date, days, created_at)
        VALUES(?,?,?,?,?,?)
        """,
        (user_id, source.strip(), destination.strip(), start_date, int(days), utc_now_iso()),
    )
    conn.commit()


def list_recent_searches(user_id: int, limit: int = 3) -> list[dict]:
    conn = get_conn()
    rows = conn.execute(
        """
        SELECT source, destination, start_date, days, created_at
        FROM search_history
        WHERE user_id=?
        ORDER BY id DESC
        LIMIT ?
        """,
        (user_id, limit),
    ).fetchall()
    return [dict(r) for r in rows]
