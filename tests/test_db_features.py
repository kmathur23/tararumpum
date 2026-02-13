import json
from pathlib import Path

import utils.db as db


def _set_test_db(monkeypatch, tmp_path: Path):
    monkeypatch.setattr(db, "DB_PATH", tmp_path / "test_users.db")


def _create_user() -> int:
    conn = db.get_conn()
    conn.execute(
        "INSERT INTO users(full_name, email, password_hash, salt, created_at) VALUES(?,?,?,?,?)",
        ("Test User", "t@example.com", b"hash", b"salt", "2026-01-01T00:00:00"),
    )
    conn.commit()
    row = conn.execute("SELECT id FROM users WHERE email=?", ("t@example.com",)).fetchone()
    return int(row["id"])


def test_wallet_add_and_floor_zero(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)
    user_id = _create_user()

    assert db.get_wallet_tokens(user_id) == 0
    assert db.add_tokens(user_id, 5) == 5
    assert db.add_tokens(user_id, -2) == 3
    assert db.add_tokens(user_id, -10) == 0


def test_subscription_monthly_activation(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)
    user_id = _create_user()

    assert db.has_pro_for_month(user_id, "2026-01") is False
    db.activate_monthly_pro(user_id, "2026-01")
    assert db.has_pro_for_month(user_id, "2026-01") is True
    assert db.has_pro_for_month(user_id, "2026-02") is False


def test_feedback_saved_with_answers(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)
    user_id = _create_user()

    answers = {"safety": "Yes", "price": "Average", "recommend": "Yes"}
    db.save_feedback(
        user_id=user_id,
        trip_ref="DEL-JAI-2026-01",
        place_name="Sample Dhaba",
        category="restaurant",
        rating=4,
        answers=answers,
        tokens_awarded=6,
    )

    conn = db.get_conn()
    row = conn.execute("SELECT place_name, answers_json, tokens_awarded FROM feedback").fetchone()
    assert row["place_name"] == "Sample Dhaba"
    assert row["tokens_awarded"] == 6
    assert json.loads(row["answers_json"]) == answers


def test_business_listing_priority_order(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)

    db.save_business_listing("A", "Basic Shop", "repair_shop", "Jaipur", "123", True, "basic")
    db.save_business_listing("B", "Priority Shop", "repair_shop", "Jaipur", "456", True, "priority")

    rows = db.list_business_listings("jaipur", "repair_shop")
    assert len(rows) == 2
    assert rows[0]["business_name"] == "Priority Shop"
    assert rows[0]["priority_score"] > rows[1]["priority_score"]


def test_reviewer_profile_public_visibility(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)
    user_id = _create_user()

    db.upsert_reviewer_profile(user_id, "RoadPro", "Frequent traveler", "roadpro@example.com", False)
    assert db.list_public_reviewers() == []

    db.upsert_reviewer_profile(user_id, "RoadPro", "Frequent traveler", "roadpro@example.com", True)
    public_rows = db.list_public_reviewers()
    assert len(public_rows) == 1
    assert public_rows[0]["display_name"] == "RoadPro"
