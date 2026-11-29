"""Add payment verification evidence and reviewer audit fields.

Revision ID: 20261130_08
Revises: 20261130_07
"""
from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "20261130_08"
down_revision = "20261130_07"
branch_labels = None
depends_on = None


def upgrade():
    op.add_column("payments", sa.Column("proof_reference", sa.String(length=500), nullable=True))
    op.add_column("payments", sa.Column(
        "verified_by_user_id", postgresql.UUID(as_uuid=True),
        sa.ForeignKey("users.id", ondelete="RESTRICT"), nullable=True
    ))
    op.add_column("payments", sa.Column("verified_at", sa.DateTime(timezone=True), nullable=True))
    op.add_column("payments", sa.Column("verification_note", sa.Text(), nullable=True))


def downgrade():
    op.drop_column("payments", "verification_note")
    op.drop_column("payments", "verified_at")
    op.drop_column("payments", "verified_by_user_id")
    op.drop_column("payments", "proof_reference")
