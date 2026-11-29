# Backend deployment readiness

## Current state

The backend in `barangay_water_backend_v6/work_v6` is a development scaffold, not a production service. The Android client does not yet have a deployed API URL or a complete live authentication/synchronization integration. Do not use this build for real consumer records, payments, or official meter readings.

## Before deployment

1. Choose a hosting provider that supports a Python 3.12 ASGI service and managed PostgreSQL.
2. Create a private production database and a separate staging database.
3. Configure the service to run database migrations as a reviewed release step, then start the ASGI app using the project's documented command.
4. Set a strong random `SECRET_KEY` and the production `DATABASE_URL` as provider-managed secrets. Never commit real secrets or consumer data to GitHub.
5. Enable HTTPS, restrict database network access, configure backups and restore testing, and set up application/database monitoring.
6. Run the backend tests and verify tenant/association isolation, authentication, authorization, and migration behavior against PostgreSQL before entering real data.
7. Complete a security review, seed an authorized initial administrator securely, and document recovery and account-revocation procedures.
8. Only after staging validation, configure the Android app with the HTTPS API base URL and complete live login, role routing, device enrollment, consumer assignment, and reading sync integration tests.

## Deployment inputs still needed

- Hosting provider and account access controlled by the project owner.
- Production domain or provider-issued HTTPS service URL.
- Managed PostgreSQL connection string and secret configuration.
- An authorized initial administrator provisioning procedure.

A URL alone does not make the current Android client production-ready. The live API flows and security checks must be completed and tested first.
