from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request
from sqlalchemy.ext.asyncio import AsyncSession

from app.core.database import get_db
from app.core.rate_limit import limiter
from app.schemas.feedback import FeedbackSubmitRequest, FeedbackSubmitResponse
from app.services.rewards import RewardsService

router = APIRouter(prefix="/feedback")


@router.post("", response_model=FeedbackSubmitResponse)
@limiter.limit("40/minute")
async def submit_feedback(
    request: Request,
    payload: FeedbackSubmitRequest,
    db: AsyncSession = Depends(get_db),
):
    rewards = RewardsService()
    try:
        feedback, awarded, balance = await rewards.submit_feedback(
            db,
            trip_id=payload.trip_id,
            user_id=payload.user_id,
            rating=payload.rating,
            answers=payload.answers,
            comments=payload.comments,
        )
        await db.commit()
        return FeedbackSubmitResponse(
            feedback_id=feedback.id,
            tokens_awarded=awarded,
            new_balance=balance,
        )
    except Exception as exc:
        await db.rollback()
        raise HTTPException(status_code=400, detail=str(exc)) from exc
