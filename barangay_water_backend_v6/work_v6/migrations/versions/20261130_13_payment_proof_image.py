"""Add private consumer online payment proof image storage.

Revision ID: 20261130_13
Revises: 20261130_12
"""
from alembic import op
import sqlalchemy as sa

revision = "20261130_13"
down_revision = "20261130_12"
branch_labels = None
depends_on = None


def upgrade():
    op.add_column("payments", sa.Column("proof_image", sa.LargeBinary(), nullable=True))
    op.add_column("payments", sa.Column("proof_content_type", sa.String(length=80), nullable=True))


def downgrade():
    op.drop_column("payments", "proof_content_type")
    op.drop_column("payments", "proof_image")
