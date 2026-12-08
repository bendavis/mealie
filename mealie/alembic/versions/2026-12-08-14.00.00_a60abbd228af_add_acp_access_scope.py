"""Store the ACP owner and household access setting."""

import sqlalchemy as sa
from alembic import op

from mealie.db.models._model_utils.guid import GUID

revision = "a60abbd228af"
down_revision = "f3662a447fd9"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column("mcp_settings", sa.Column("acp_owner_only", sa.Boolean(), server_default=sa.false(), nullable=False))
    op.add_column("mcp_settings", sa.Column("acp_owner_id", GUID()))
    op.add_column("mcp_settings", sa.Column("acp_household_id", GUID()))


def downgrade() -> None:
    op.drop_column("mcp_settings", "acp_household_id")
    op.drop_column("mcp_settings", "acp_owner_id")
    op.drop_column("mcp_settings", "acp_owner_only")
