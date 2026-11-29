"""Association GCash and Maya account settings.

Revision ID: 20261130_07
Revises: 20261123_06
"""
from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "20261130_07"
down_revision = "20261123_06"
branch_labels = None
depends_on = None


def upgrade():
    op.create_table(
        "association_payment_settings",
        sa.Column("association_id", postgresql.UUID(as_uuid=True),
                  sa.ForeignKey("associations.id", ondelete="RESTRICT"), primary_key=True),
        sa.Column("gcash_number", sa.String(length=40), nullable=True),
        sa.Column("maya_number", sa.String(length=40), nullable=True),
        sa.Column("updated_by_user_id", postgresql.UUID(as_uuid=True),
                  sa.ForeignKey("users.id", ondelete="RESTRICT"), nullable=True),
        sa.Column("updated_at", sa.DateTime(timezone=True),
                  server_default=sa.func.now(), nullable=False),
    )
    # Grant the new settings permission to existing Association Admin roles.
    op.execute("""
        INSERT INTO permissions (id, code, description)
        VALUES (gen_random_uuid(), 'payment.settings.manage',
                'Manage association GCash and Maya payment account settings')
        ON CONFLICT (code) DO NOTHING
    """)
    op.execute("""
        INSERT INTO role_permissions (id, role_id, permission_id)
        SELECT gen_random_uuid(), r.id, p.id
        FROM roles r
        CROSS JOIN permissions p
        WHERE r.scope = 'association'
          AND r.name = 'Association Admin'
          AND p.code = 'payment.settings.manage'
          AND NOT EXISTS (
              SELECT 1 FROM role_permissions rp
              WHERE rp.role_id = r.id AND rp.permission_id = p.id
          )
    """)


def downgrade():
    op.drop_table("association_payment_settings")
