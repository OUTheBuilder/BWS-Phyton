"""Add association overdue penalty settings and bill penalty ledger.

Revision ID: 20261130_14
Revises: 20261130_13
"""
from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "20261130_14"
down_revision = "20261130_13"
branch_labels = None
depends_on = None


def upgrade():
    op.create_table(
        "association_billing_settings",
        sa.Column("association_id", postgresql.UUID(as_uuid=True), sa.ForeignKey("associations.id", ondelete="RESTRICT"), primary_key=True),
        sa.Column("grace_period_days", sa.Integer(), nullable=False, server_default="0"),
        sa.Column("penalty_type", sa.String(length=20), nullable=False, server_default="flat"),
        sa.Column("penalty_value", sa.Numeric(12, 2), nullable=False, server_default="0"),
        sa.Column("updated_by_user_id", postgresql.UUID(as_uuid=True), sa.ForeignKey("users.id", ondelete="RESTRICT"), nullable=True),
        sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
    )
    op.create_table(
        "bill_penalties",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True),
        sa.Column("association_id", postgresql.UUID(as_uuid=True), sa.ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False),
        sa.Column("bill_id", postgresql.UUID(as_uuid=True), sa.ForeignKey("bills.id", ondelete="RESTRICT"), nullable=False),
        sa.Column("amount", sa.Numeric(14, 2), nullable=False),
        sa.Column("penalty_type", sa.String(length=20), nullable=False),
        sa.Column("description", sa.String(length=500), nullable=False),
        sa.Column("days_overdue", sa.Integer(), nullable=True),
        sa.Column("created_by_user_id", postgresql.UUID(as_uuid=True), sa.ForeignKey("users.id", ondelete="RESTRICT"), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.CheckConstraint("amount > 0", name="ck_bill_penalty_positive"),
        sa.CheckConstraint("penalty_type IN ('automatic', 'manual')", name="ck_bill_penalty_type"),
    )
    op.create_index("ix_bill_penalties_association_id", "bill_penalties", ["association_id"])
    op.create_index("ix_bill_penalties_bill_id", "bill_penalties", ["bill_id"])
    op.create_index(
        "uq_one_automatic_penalty_per_bill", "bill_penalties", ["bill_id"],
        unique=True, postgresql_where=sa.text("penalty_type = 'automatic'"),
    )


def downgrade():
    op.drop_index("uq_one_automatic_penalty_per_bill", table_name="bill_penalties")
    op.drop_index("ix_bill_penalties_bill_id", table_name="bill_penalties")
    op.drop_index("ix_bill_penalties_association_id", table_name="bill_penalties")
    op.drop_table("bill_penalties")
    op.drop_table("association_billing_settings")
