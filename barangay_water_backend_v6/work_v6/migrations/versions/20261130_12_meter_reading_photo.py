"""Add private meter reading photo storage.

Revision ID: 20261130_12
Revises: 20261130_11
"""
from alembic import op
import sqlalchemy as sa

revision = "20261130_12"
down_revision = "20261130_11"
branch_labels = None
depends_on = None


def upgrade():
    op.add_column("reading_submissions", sa.Column("photo_image", sa.LargeBinary(), nullable=True))
    op.add_column("reading_submissions", sa.Column("photo_content_type", sa.String(length=80), nullable=True))


def downgrade():
    op.drop_column("reading_submissions", "photo_content_type")
    op.drop_column("reading_submissions", "photo_image")
