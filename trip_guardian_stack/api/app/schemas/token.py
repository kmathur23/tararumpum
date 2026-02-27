import datetime as dt
from pydantic import BaseModel


class TokenBalanceResponse(BaseModel):
    user_id: str
    balance: int
    premium_until: dt.datetime | None


class RedeemRequest(BaseModel):
    user_id: str


class RedeemResponse(BaseModel):
    success: bool
    balance: int
    premium_until: dt.datetime | None
    message: str
