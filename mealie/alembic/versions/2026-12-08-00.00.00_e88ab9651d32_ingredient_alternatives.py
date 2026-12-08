"""Support ingredient alternatives with their own amounts and units."""

import sqlalchemy as sa
from alembic import op

from mealie.db.models._model_utils.guid import GUID
from mealie.search import alternatives_v2

revision = "e88ab9651d32"
down_revision = "771199888943"
branch_labels = None
depends_on = None


def upgrade() -> None:
    with op.batch_alter_table("recipes_ingredients_substitutions") as batch:
        batch.add_column(sa.Column("alternative_quantity", sa.Float(), nullable=True))
        batch.add_column(sa.Column("alternative_unit_id", GUID(), nullable=True))
        batch.create_foreign_key("fk_recipe_alternative_unit", "ingredient_units", ["alternative_unit_id"], ["id"])
        batch.create_index("ix_recipes_ingredients_substitutions_alternative_unit_id", ["alternative_unit_id"])
    op.add_column("shopping_list_items", sa.Column("alternatives", sa.JSON(), nullable=True))
    alternatives_v2.install(op.get_bind())


def downgrade() -> None:
    alternatives_v2.uninstall(op.get_bind())
    op.drop_column("shopping_list_items", "alternatives")
    with op.batch_alter_table("recipes_ingredients_substitutions") as batch:
        batch.drop_index("ix_recipes_ingredients_substitutions_alternative_unit_id")
        batch.drop_constraint("fk_recipe_alternative_unit", type_="foreignkey")
        batch.drop_column("alternative_unit_id")
        batch.drop_column("alternative_quantity")
