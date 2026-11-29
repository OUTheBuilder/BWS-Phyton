from fastapi import FastAPI
from app.core.config import settings
from app.api.health import router as health_router
from app.api.auth import router as auth_router
from app.api.staff import router as staff_router
from app.api.organizations import router as organizations_router
from app.api.consumers import router as consumers_router
from app.api.readings import router as readings_router
from app.api.payments import router as payments_router
from app.api.billing import router as billing_router
from app.api.consumer_portal import router as consumer_portal_router

app = FastAPI(title=settings.APP_NAME, version="0.6.0")
app.include_router(health_router, prefix=settings.API_V1_PREFIX)
app.include_router(auth_router, prefix=settings.API_V1_PREFIX)
app.include_router(staff_router, prefix=settings.API_V1_PREFIX)
app.include_router(organizations_router, prefix=settings.API_V1_PREFIX)
app.include_router(consumers_router, prefix=settings.API_V1_PREFIX)
app.include_router(readings_router, prefix=settings.API_V1_PREFIX)
app.include_router(payments_router, prefix=settings.API_V1_PREFIX)
app.include_router(billing_router, prefix=settings.API_V1_PREFIX)
app.include_router(consumer_portal_router, prefix=settings.API_V1_PREFIX)

@app.get("/")
def root():
    return {"name": settings.APP_NAME, "status": "running", "version": "0.6.0"}
