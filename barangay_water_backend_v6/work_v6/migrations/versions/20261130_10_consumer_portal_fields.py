"""Add consumer photo visibility and online payment bill target.

Revision ID: 20261130_10
Revises: 20261130_09
"""
from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "20261130_10"
down_revision = "20261130_09"
branch_labels = None
depends_on = None


def upgrade():
    op.add_column(
        "consumers",
        sa.Column("show_meter_photo", sa.Boolean(), server_default=sa.false(), nullable=False),
    )
    op.add_column(
        "payments",
        sa.Column("target_bill_id", postgresql.UUID(as_uuid=True),
                  sa.ForeignKey("bills.id", ondelete="RESTRICT"), nullable=True),
    )


def downgrade():
    op.drop_column("payments", "target_bill_id")
    op.drop_column("consumers", "show_meter_photo")
