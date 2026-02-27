from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.rate_limit import limiter
from app.schemas.token import RedeemRequest, RedeemResponse, TokenBalanceResponse
from app.services.rewards import RewardsService

router = APIRouter(prefix="/tokens")


@router.get("/{user_id}", response_model=TokenBalanceResponse)
@limiter.limit("80/minute")
async def token_balance(request: Request, user_id: str, db: AsyncSession = Depends(get_db)):
    rewards = RewardsService()
    try:
        user = await rewards.get_user(db, user_id)
        balance = await rewards.get_balance(db, user_id)
        return TokenBalanceResponse(user_id=user_id, balance=balance, premium_until=user.premium_until)
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc


@router.post("/redeem", response_model=RedeemResponse)
@limiter.limit("20/minute")
async def redeem(request: Request, payload: RedeemRequest, db: AsyncSession = Depends(get_db)):
    rewards = RewardsService()
    try:
        success, balance, premium_until, message = await rewards.redeem_premium_trial(db, payload.user_id)
        await db.commit()
        return RedeemResponse(
            success=success,
            balance=balance,
            premium_until=premium_until,
            message=message,
        )
    except ValueError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc
    except Exception as exc:
        await db.rollback()
        raise HTTPException(status_code=400, detail=str(exc)) from exc
