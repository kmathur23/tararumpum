from __future__ import annotations

import datetime as dt

from sqlalchemy import Select, func, select
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.config import get_settings
from app.models.feedback import Feedback
from app.models.token_ledger import TokenLedger
from app.models.user import User


class RewardsService:
    def __init__(self) -> None:
        self.settings = get_settings()

    async def get_or_create_user(self, db: AsyncSession, email: str, name: str) -> User:
        row = await db.execute(select(User).where(User.email == email))
        user = row.scalar_one_or_none()
        if user:
            if name and user.name != name:
                user.name = name
                await db.flush()
            return user

        user = User(email=email, name=name)
        db.add(user)
        await db.flush()
        return user

    async def get_user(self, db: AsyncSession, user_id: str) -> User:
        row = await db.execute(select(User).where(User.id == user_id))
        user = row.scalar_one_or_none()
        if not user:
            raise ValueError("User not found")
        return user

    async def add_tokens(
        self,
        db: AsyncSession,
        user_id: str,
        delta: int,
        reason: str,
        trip_id: str | None = None,
        details: dict | None = None,
    ) -> None:
        entry = TokenLedger(
            user_id=user_id,
            trip_id=trip_id,
            delta=delta,
            reason=reason,
            details=details or {},
        )
        db.add(entry)
        await db.flush()

    async def get_balance(self, db: AsyncSession, user_id: str) -> int:
        stmt: Select = select(func.coalesce(func.sum(TokenLedger.delta), 0)).where(TokenLedger.user_id == user_id)
        row = await db.execute(stmt)
        return int(row.scalar_one())

    async def submit_feedback(
        self,
        db: AsyncSession,
        trip_id: str,
        user_id: str,
        rating: int,
        answers: dict,
        comments: str,
    ) -> tuple[Feedback, int, int]:
        feedback = Feedback(
            trip_id=trip_id,
            user_id=user_id,
            rating=rating,
            answers=answers,
            comments=comments,
        )
        db.add(feedback)

        reward = self.settings.token_feedback_reward
        if rating >= 4:
            reward += 5

        await self.add_tokens(
            db,
            user_id=user_id,
            delta=reward,
            reason="trip_feedback",
            trip_id=trip_id,
            details={"rating": rating},
        )
        await db.flush()

        balance = await self.get_balance(db, user_id)
        return feedback, reward, balance

    async def redeem_premium_trial(self, db: AsyncSession, user_id: str) -> tuple[bool, int, dt.datetime | None, str]:
        user = await self.get_user(db, user_id)
        balance = await self.get_balance(db, user_id)
        cost = self.settings.token_redeem_cost

        if balance < cost:
            return False, balance, user.premium_until, f"Need {cost} tokens, current balance is {balance}."

        await self.add_tokens(db, user_id, delta=-cost, reason="redeem_premium_trial")

        now = dt.datetime.utcnow()
        base = user.premium_until if user.premium_until and user.premium_until > now else now
        user.premium_until = base + dt.timedelta(days=self.settings.premium_trial_days)
        await db.flush()

        balance_after = await self.get_balance(db, user_id)
        return True, balance_after, user.premium_until, "Premium trial activated."
