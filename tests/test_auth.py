from pathlib import Path

import utils.db as db
from utils.auth import register_user, verify_login


def _set_test_db(monkeypatch, tmp_path: Path):
    monkeypatch.setattr(db, "DB_PATH", tmp_path / "test_users.db")


def test_register_and_login_success(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)

    ok, msg = register_user("Kapil", "kapil@example.com", "strongpass1")
    assert ok is True
    assert "successful" in msg.lower()

    ok_login, msg_login, user = verify_login("kapil@example.com", "strongpass1")
    assert ok_login is True
    assert "login successful" in msg_login.lower()
    assert user is not None
    assert user["email"] == "kapil@example.com"


def test_register_rejects_short_password(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)

    ok, msg = register_user("Kapil", "kapil@example.com", "short")
    assert ok is False
    assert "at least 8" in msg.lower()


def test_register_duplicate_email(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)

    register_user("Kapil", "kapil@example.com", "strongpass1")
    ok, msg = register_user("Kapil2", "kapil@example.com", "strongpass2")

    assert ok is False
    assert "already registered" in msg.lower()


def test_login_unknown_user(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)

    ok, msg, user = verify_login("unknown@example.com", "somepass11")
    assert ok is False
    assert "no such user" in msg.lower()
    assert user is None


def test_login_wrong_password(monkeypatch, tmp_path):
    _set_test_db(monkeypatch, tmp_path)

    register_user("Kapil", "kapil@example.com", "strongpass1")
    ok, msg, user = verify_login("kapil@example.com", "badpass11")

    assert ok is False
    assert "invalid password" in msg.lower()
    assert user is None
