"""Phase 3E: offline meter-reading synchronization and correction workflows.

Revision ID: 20261123_06
Revises: None (v0.5 archive did not include a versioned migration)
"""
from alembic import op
import sqlalchemy as sa

revision = "20261123_06"
down_revision = None
branch_labels = None
depends_on = None


def upgrade():
    # v0.5 did not ship a versioned Alembic migration. create_all(checkfirst)
    # therefore supports both an existing v0.5 database (adds only missing
    # Phase 3E tables) and a clean development database (creates the schema).
    from app import models  # noqa: F401 - register all mapped tables
    from app.db.base import Base
    Base.metadata.create_all(bind=op.get_bind(), checkfirst=True)


def downgrade():
    op.drop_table("reader_consumer_assignments")
    op.drop_table("reading_requests")
    op.drop_table("reading_sync_events")
    op.drop_table("reading_corrections")
    op.drop_table("reading_submissions")
    op.drop_table("reading_devices")
