import datetime as dt

import pytest
from sqlalchemy.ext.asyncio import async_sessionmaker, create_async_engine

import app.models  # noqa: F401
from app.core.database import Base
from app.services.rewards import RewardsService


@pytest.mark.asyncio
async def test_feedback_rewards_and_redeem_flow(tmp_path):
    db_file = tmp_path / "tokens.db"
    engine = create_async_engine(f"sqlite+aiosqlite:///{db_file}")
    SessionLocal = async_sessionmaker(bind=engine, expire_on_commit=False)

    async with engine.begin() as conn:
        await conn.run_sync(Base.metadata.create_all)

    rewards = RewardsService()

    async with SessionLocal() as db:
        user = await rewards.get_or_create_user(db, "a@example.com", "A")
        await db.commit()

        feedback, awarded, balance = await rewards.submit_feedback(
            db,
            trip_id="trip-1",
            user_id=user.id,
            rating=5,
            answers={"q1": "good"},
            comments="Great",
        )
        assert feedback.id is not None
        assert awarded >= 20
        assert balance >= awarded
        await db.commit()

        # Top-up to ensure redeem succeeds under default token cost.
        await rewards.add_tokens(db, user.id, delta=300, reason="test_top_up")
        await db.commit()

        success, balance_after, premium_until, message = await rewards.redeem_premium_trial(db, user.id)
        await db.commit()

        assert success is True
        assert "Premium" in message
        assert premium_until is not None
        assert premium_until > dt.datetime.utcnow()
        assert balance_after < balance + 300

    await engine.dispose()
