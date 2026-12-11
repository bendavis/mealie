"""Add household freezer inventory and thaw plans."""

import sqlalchemy as sa
from alembic import op

from mealie.db.models._model_utils.datetime import NaiveDateTime
from mealie.db.models._model_utils.guid import GUID

revision = "c1e84fa26d90"
down_revision = "a60abbd228af"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "freezer_items",
        sa.Column("id", GUID(), primary_key=True),
        sa.Column("group_id", GUID(), sa.ForeignKey("groups.id", ondelete="CASCADE"), nullable=False),
        sa.Column("household_id", GUID(), sa.ForeignKey("households.id", ondelete="CASCADE"), nullable=False),
        sa.Column("name", sa.String(150), nullable=False),
        sa.Column("amount", sa.String(80), nullable=False),
        sa.Column("location", sa.String(80), nullable=False),
        sa.Column("frozen_on", sa.Date()),
        sa.Column("food_id", GUID(), sa.ForeignKey("ingredient_foods.id", ondelete="SET NULL")),
        sa.Column("meal_plan_id", sa.Integer(), sa.ForeignKey("group_meal_plans.id", ondelete="SET NULL")),
        sa.Column("planned_date", sa.Date()),
        sa.Column("thaw_days", sa.Integer()),
        sa.Column("created_at", NaiveDateTime()),
        sa.Column("update_at", NaiveDateTime()),
    )
    for column in ("group_id", "household_id", "food_id", "meal_plan_id", "created_at"):
        op.create_index(f"ix_freezer_items_{column}", "freezer_items", [column])


def downgrade() -> None:
    op.drop_table("freezer_items")
