from fastapi import APIRouter

from app.api.routes import feedback, guardian, health, tokens, trips

api_router = APIRouter()
api_router.include_router(health.router, tags=["health"])
api_router.include_router(trips.router, prefix="/trips", tags=["trips"])
api_router.include_router(guardian.router, prefix="/trips", tags=["guardian"])
api_router.include_router(feedback.router, tags=["feedback"])
api_router.include_router(tokens.router, tags=["tokens"])
