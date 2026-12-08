"""Store a group's encrypted Jev API key."""

import sqlalchemy as sa
from alembic import op

revision = "f3662a447fd9"
down_revision = "7f998c53b602"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column("ai_provider_settings", sa.Column("jev_key_encrypted", sa.Text(), nullable=True))


def downgrade() -> None:
    op.drop_column("ai_provider_settings", "jev_key_encrypted")
