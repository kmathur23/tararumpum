from pydantic import BaseModel, Field


class FeedbackSubmitRequest(BaseModel):
    trip_id: str
    user_id: str
    rating: int = Field(ge=1, le=5)
    answers: dict = Field(default_factory=dict)
    comments: str = ""


class FeedbackSubmitResponse(BaseModel):
    feedback_id: str
    tokens_awarded: int
    new_balance: int
