from pydantic_settings import BaseSettings, SettingsConfigDict

class Settings(BaseSettings):
    APP_NAME: str = "Barangay Water System API"
    APP_ENV: str = "development"
    API_V1_PREFIX: str = "/api/v1"
    DATABASE_URL: str = "postgresql+psycopg://postgres:change-me@localhost:5432/barangay_water"
    SECRET_KEY: str = "development-only-change-this-secret"
    ACCESS_TOKEN_MINUTES: int = 30
    model_config = SettingsConfigDict(env_file=".env", extra="ignore")

settings = Settings()
