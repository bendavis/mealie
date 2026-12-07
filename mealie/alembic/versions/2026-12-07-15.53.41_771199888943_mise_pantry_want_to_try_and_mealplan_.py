"""mise_pantry_want_to_try_and_mealplan_cooked

Revision ID: 771199888943
Revises: c4d8e2f61a93
Create Date: 2026-12-07 15:53:41.898597

"""

import sqlalchemy as sa
from alembic import op

import mealie.db.migration_types

# revision identifiers, used by Alembic.
revision = "771199888943"
down_revision: str | None = "c4d8e2f61a93"
branch_labels: str | tuple[str, ...] | None = None
depends_on: str | tuple[str, ...] | None = None


def upgrade():
    with op.batch_alter_table("households_to_ingredient_foods", schema=None) as batch_op:
        batch_op.add_column(sa.Column("stock_status", sa.String(), nullable=False, server_default="in_stock"))

    with op.batch_alter_table("households_to_recipes", schema=None) as batch_op:
        batch_op.add_column(sa.Column("want_to_try", sa.Boolean(), nullable=False, server_default=sa.text("false")))
        batch_op.add_column(sa.Column("want_to_try_at", mealie.db.migration_types.NaiveDateTime(), nullable=True))

    with op.batch_alter_table("group_meal_plans", schema=None) as batch_op:
        batch_op.add_column(sa.Column("cooked", sa.Boolean(), nullable=False, server_default=sa.text("false")))
        batch_op.add_column(sa.Column("timeline_event_id", mealie.db.migration_types.GUID(), nullable=True))
        batch_op.create_index(batch_op.f("ix_group_meal_plans_timeline_event_id"), ["timeline_event_id"], unique=False)
        batch_op.create_foreign_key(
            "fk_group_meal_plans_timeline_event_id",
            "recipe_timeline_events",
            ["timeline_event_id"],
            ["id"],
            ondelete="SET NULL",
        )


def downgrade():
    with op.batch_alter_table("group_meal_plans", schema=None) as batch_op:
        batch_op.drop_constraint("fk_group_meal_plans_timeline_event_id", type_="foreignkey")
        batch_op.drop_index(batch_op.f("ix_group_meal_plans_timeline_event_id"))
        batch_op.drop_column("timeline_event_id")
        batch_op.drop_column("cooked")

    with op.batch_alter_table("households_to_recipes", schema=None) as batch_op:
        batch_op.drop_column("want_to_try_at")
        batch_op.drop_column("want_to_try")

    with op.batch_alter_table("households_to_ingredient_foods", schema=None) as batch_op:
        batch_op.drop_column("stock_status")
