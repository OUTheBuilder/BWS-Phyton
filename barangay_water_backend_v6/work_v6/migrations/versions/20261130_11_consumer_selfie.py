"""Add private consumer selfie image storage.

Revision ID: 20261130_11
Revises: 20261130_10
"""
from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "20261130_11"
down_revision = "20261130_10"
branch_labels = None
depends_on = None


def upgrade():
    op.add_column("consumers", sa.Column("selfie_image", sa.LargeBinary(), nullable=True))
    op.add_column("consumers", sa.Column("selfie_content_type", sa.String(length=80), nullable=True))
    op.add_column("consumers", sa.Column(
        "selfie_uploaded_by_user_id", postgresql.UUID(as_uuid=True),
        sa.ForeignKey("users.id", ondelete="RESTRICT"), nullable=True
    ))
    op.add_column("consumers", sa.Column("selfie_uploaded_at", sa.DateTime(timezone=True), nullable=True))


def downgrade():
    op.drop_column("consumers", "selfie_uploaded_at")
    op.drop_column("consumers", "selfie_uploaded_by_user_id")
    op.drop_column("consumers", "selfie_content_type")
    op.drop_column("consumers", "selfie_image")
