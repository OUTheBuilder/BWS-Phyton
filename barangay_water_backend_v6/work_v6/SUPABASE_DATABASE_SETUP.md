# Supabase PostgreSQL setup

This backend uses SQLAlchemy + Psycopg and can connect to a Supabase-hosted PostgreSQL database. Supabase provides the database; it does **not** host this FastAPI application. The API still needs an application host (or another server) before Android devices can use it over the internet.

## Connection settings

Use the Supabase **Session pooler** URI connection details for deployments that need IPv4 compatibility.

For this project, the non-secret connection parts are:

- Host: `aws-0-ap-northeast-1.pooler.supabase.com`
- Port: `5432`
- Database: `postgres`
- User: `postgres.caidigwhqtiiedqixgcb`

Set the backend environment variable `DATABASE_URL` to this format (replace the placeholder only in the hosting provider's secret/environment settings):

```text
postgresql+psycopg://postgres.caidigwhqtiiedqixgcb:YOUR_DATABASE_PASSWORD@aws-0-ap-northeast-1.pooler.supabase.com:5432/postgres
```

Do not commit a real database password, place it in source code, or send it in chat. If the password contains URI-reserved characters, percent-encode them before putting it in the URI. Keep the URL scheme as `postgresql+psycopg://` because this backend uses the Psycopg SQLAlchemy driver.

## Required application secrets

Set these as environment variables on the API host:

- `DATABASE_URL`: the connection string above, with the actual database password entered privately in the host's secret settings.
- `SECRET_KEY`: a newly generated, random secret of at least 32 bytes. Never use the example/development value.
- `APP_ENV`: `production`
- `ACCESS_TOKEN_MINUTES`: `30` (or the reviewed deployment value).

## Database migration

From this directory, after configuring `DATABASE_URL` in the environment where the command runs:

```bash
alembic upgrade head
```

Run migrations only after reviewing the target database and taking a backup if it contains data. Do not run destructive or unreviewed migrations against production.

## Important deployment distinction

Supabase is the managed PostgreSQL database in this setup. It does not automatically deploy or run `app.main:app`. The FastAPI backend must separately be deployed to an application host and configured with the same private `DATABASE_URL` and `SECRET_KEY`. Configure the Android app with the deployed API base URL only after the API is live and tested.

## Before real barangay use

The repository README lists remaining production work, including PostgreSQL concurrency and tenant-isolation tests, login throttling, refresh-token revocation, row-level security, audit protections, TLS, secret management, backup/restore drills, and independent security review. The Android client also still needs live authentication and backend sync integration. A successful database connection alone does not make the app production-ready.
