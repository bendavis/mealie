"""Store the Ask AI provider and user conversations."""

import sqlalchemy as sa
from alembic import op

from mealie.db.models._model_utils.guid import GUID

revision = "7f998c53b602"
down_revision = "e88ab9651d32"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column("mcp_settings", sa.Column("ask_ai_provider", sa.String(16), server_default="api", nullable=False))
    op.create_table(
        "ask_ai_conversations",
        sa.Column("id", sa.Integer(), primary_key=True),
        sa.Column("created_at", sa.DateTime()),
        sa.Column("update_at", sa.DateTime()),
        sa.Column("user_id", GUID(), sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False, unique=True),
        sa.Column("household_id", GUID(), sa.ForeignKey("households.id", ondelete="CASCADE"), nullable=False),
        sa.Column("group_id", GUID(), sa.ForeignKey("groups.id", ondelete="CASCADE"), nullable=False),
        sa.Column("provider", sa.String(16), nullable=False),
        sa.Column("session_id", sa.String(255), nullable=False),
        sa.Column("messages", sa.JSON(), nullable=False),
    )
    op.create_index("ix_ask_ai_conversations_created_at", "ask_ai_conversations", ["created_at"])


def downgrade() -> None:
    op.drop_table("ask_ai_conversations")
    op.drop_column("mcp_settings", "ask_ai_provider")
