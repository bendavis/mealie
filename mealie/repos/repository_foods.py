from collections.abc import Sequence

from pydantic import UUID4
from sqlalchemy import Table, delete, func, select, update
from sqlalchemy.dialects.postgresql import Insert as PostgresInsert
from sqlalchemy.dialects.postgresql import insert as postgres_insert
from sqlalchemy.dialects.sqlite import Insert as SQLiteInsert
from sqlalchemy.dialects.sqlite import insert as sqlite_insert
from sqlalchemy.orm import joinedload, with_expression

from mealie.db.models.household.freezer import FreezerItemModel
from mealie.db.models.household.shopping_list import ShoppingListItem
from mealie.db.models.recipe.ingredient import (
    IngredientFoodModel,
    RecipeIngredientModel,
    RecipeIngredientSubstitutionModel,
    households_to_ingredient_foods,
)
from mealie.schema.recipe.recipe_ingredient import IngredientFoodOut

from .repository_generic import GroupRepositoryGeneric


class RepositoryFood(GroupRepositoryGeneric[IngredientFoodOut, IngredientFoodModel]):
    def _insert(self, table: Table) -> PostgresInsert | SQLiteInsert:
        insert = postgres_insert if self.session.get_bind().dialect.name == "postgresql" else sqlite_insert
        return insert(table)

    def _query(self, override_schema=None, with_options=True):
        q = super()._query(override_schema=override_schema, with_options=with_options)
        count_sq = (
            select(func.count(func.distinct(RecipeIngredientModel.recipe_id)))
            .where(RecipeIngredientModel.food_id == IngredientFoodModel.id)
            .correlate(IngredientFoodModel)
            .scalar_subquery()
        )
        return q.options(with_expression(IngredientFoodModel.recipe_count, count_sq))

    def _get_food(self, id: UUID4) -> IngredientFoodModel:
        stmt = select(self.model).filter_by(**self._filter_builder(**{"id": id}))
        return self.session.execute(stmt).scalars().one()

    def get_on_hand_ids(self, household_id: UUID4) -> set[UUID4]:
        """The ids of the group's foods that the household keeps on hand."""
        stmt = (
            select(households_to_ingredient_foods.c.food_id)
            .join(IngredientFoodModel, IngredientFoodModel.id == households_to_ingredient_foods.c.food_id)
            .where(households_to_ingredient_foods.c.household_id == household_id)
        )
        if self.group_id:
            stmt = stmt.where(IngredientFoodModel.group_id == self.group_id)
        return set(self.session.execute(stmt).scalars().all())

    def get_stock_statuses(self, household_id: UUID4) -> dict[UUID4, str]:
        """Returns {food_id: stock_status} ('in_stock' | 'low') for the household's pantry foods."""
        link = households_to_ingredient_foods.c
        stmt = (
            select(link.food_id, link.stock_status)
            .join(IngredientFoodModel, IngredientFoodModel.id == link.food_id)
            .where(link.household_id == household_id)
        )
        if self.group_id:
            stmt = stmt.where(IngredientFoodModel.group_id == self.group_id)
        return {row.food_id: row.stock_status for row in self.session.execute(stmt).all()}

    def list_pantry_stock(self, household_id: UUID4) -> list[tuple[UUID4, str, str]]:
        link = households_to_ingredient_foods.c
        stmt = (
            select(IngredientFoodModel.id, IngredientFoodModel.name, link.stock_status)
            .join(households_to_ingredient_foods, IngredientFoodModel.id == link.food_id)
            .filter_by(**self._filter_builder())
            .where(link.household_id == household_id)
            .order_by(IngredientFoodModel.name, IngredientFoodModel.id)
        )
        return [(food_id, name or "", status) for food_id, name, status in self.session.execute(stmt)]

    def set_stock_status(self, food_id: UUID4, household_id: UUID4, stock_status: str) -> IngredientFoodOut | None:
        """
        Sets a 3-state pantry status ('in_stock', 'low', 'out') for one household on a food.
        'out' removes the row; 'in_stock' and 'low' upsert with the status.
        """
        if self.get_one(food_id) is None:
            return None

        if stock_status == "out":
            link = households_to_ingredient_foods.c
            self.session.execute(
                delete(households_to_ingredient_foods).where(link.food_id == food_id, link.household_id == household_id)
            )
        else:
            self._upsert_stock_status(food_id, household_id, "low" if stock_status == "low" else "in_stock")

        self.session.commit()
        self.session.expire_all()
        return self.get_one(food_id)

    def set_stock_statuses(self, household_id: UUID4, statuses: dict[UUID4, str]) -> dict[UUID4, str]:
        """
        Sets the pantry status ('in_stock', 'low', 'out') of many foods for one household in one commit,
        and returns {food_id: name}. If a food is not in the group, raises ValueError and changes nothing.
        """
        found: dict[UUID4, str] = {
            food_id: name or ""
            for food_id, name in self.session.execute(
                select(IngredientFoodModel.id, IngredientFoodModel.name)
                .filter_by(**self._filter_builder())
                .where(IngredientFoodModel.id.in_(statuses))
            )
        }
        if missing := [str(food_id) for food_id in statuses if food_id not in found]:
            raise ValueError(f"Food not found in this group: {', '.join(missing)}")

        if out := [food_id for food_id, status in statuses.items() if status == "out"]:
            link = households_to_ingredient_foods.c
            self.session.execute(
                delete(households_to_ingredient_foods).where(link.household_id == household_id, link.food_id.in_(out))
            )
        for food_id, status in statuses.items():
            if status != "out":
                self._upsert_stock_status(food_id, household_id, "low" if status == "low" else "in_stock")
        self.session.commit()
        self.session.expire_all()
        return found

    def _upsert_stock_status(self, food_id: UUID4, household_id: UUID4, stock_status: str) -> None:
        insert = self._insert(households_to_ingredient_foods)
        self.session.execute(
            insert.values(food_id=food_id, household_id=household_id, stock_status=stock_status).on_conflict_do_update(
                index_elements=["household_id", "food_id"], set_={"stock_status": stock_status}
            )
        )

    def add_to_pantry(
        self, name: str, group_id: UUID4, household_id: UUID4, *, can_create: bool
    ) -> IngredientFoodOut | None:
        table = IngredientFoodModel.__table__
        food_id = self.session.scalar(
            select(IngredientFoodModel.id)
            .where(IngredientFoodModel.group_id == group_id, func.lower(IngredientFoodModel.name) == name.lower())
            .order_by((IngredientFoodModel.name == name).desc(), IngredientFoodModel.id)
            .limit(1)
        )
        if food_id is None:
            if not can_create:
                return None
            insert = self._insert(table)
            food_id = self.session.execute(
                insert.values(name=name, name_normalized=IngredientFoodModel.normalize(name), group_id=group_id)
                .on_conflict_do_update(index_elements=["name", "group_id"], set_={"name": insert.excluded.name})
                .returning(table.c.id)
            ).scalar_one()
        self._upsert_stock_status(food_id, household_id, "in_stock")
        self.session.commit()
        return self.get_one(food_id)

    def set_on_hand(self, food_id: UUID4, household_id: UUID4, on_hand: bool) -> IngredientFoodOut | None:
        """
        Adds or removes the on-hand flag of one household on a food. The flags of other households stay as they are.

        Returns None if the food is not in this group.
        """
        return self.set_stock_status(food_id, household_id, "in_stock" if on_hand else "out")

    def get_empty(self) -> Sequence[IngredientFoodModel]:
        # a food is only "unused" if it's absent from both recipe ingredients and
        # shopping list items; IngredientFoodModel has no ORM relationship to
        # ShoppingListItem, so we check the latter via an EXISTS subquery
        used_in_shopping_lists = (
            select(ShoppingListItem.id)
            .where(ShoppingListItem.food_id == IngredientFoodModel.id)
            .correlate(IngredientFoodModel)
            .exists()
        )
        stmt = (
            select(IngredientFoodModel)
            .filter(~IngredientFoodModel.ingredients.any(), ~used_in_shopping_lists)
            .filter_by(**self._filter_builder())
        )
        return self.session.execute(stmt).scalars().all()

    def _merge_substitutions(self, from_model: IngredientFoodModel, to_model: IngredientFoodModel) -> None:
        """
        Moves both directions of the merged-away food's substitutions onto the target.

        Left alone these are cascade-deleted with the food, silently dropping substitutions
        the user never touched. Substitutions that would become self-referential or duplicate once
        the two foods are one are deliberately left behind to go with it.
        """

        to_food = to_model.id

        # both sides are read up front, so the sets aren't invalidated as rows are moved
        existing_substitute_ids = {row.substitute_food_id for row in to_model.substitutions if row.substitute_food_id}
        existing_source_ids = {row.food_id for row in to_model.substitution_references}
        outbound = list(from_model.substitutions)
        inbound = list(from_model.substitution_references)

        for row in outbound:
            if row.substitute_food_id is not None:
                # `from -> to` becomes a self-substitution once the foods are one, and
                # `from -> S` duplicates an existing `to -> S`
                if row.substitute_food_id == to_food or row.substitute_food_id in existing_substitute_ids:
                    continue

                existing_substitute_ids.add(row.substitute_food_id)

            # note-only substitutions carry no food reference and always survive the merge
            to_model.substitutions.append(row)

        for row in inbound:
            # `to -> from` is the mirror self-substitution, and `X -> from` duplicates an `X -> to`
            if row.food_id == to_food or row.food_id in existing_source_ids:
                continue

            existing_source_ids.add(row.food_id)
            to_model.substitution_references.append(row)

    def _merge_recipe_substitutions(self, from_food: UUID4, to_food: UUID4) -> None:
        """
        Repoints the recipe-tier substitutions aimed at the merged-away food.

        These rows hang off ingredient lines rather than off the food, so moving the ingredients
        does not carry them along; left alone they are cascade-deleted with the food, dropping
        substitutions the recipes still want. Rows that would become self-referential or
        duplicate once the two foods are one are deleted instead, since that is what they say.
        """

        # both ids are matched, so this reads the same whether or not the ingredient move has
        # been flushed yet: either way those ingredients end up calling for the target
        merged_food_ids = [from_food, to_food]
        stmt = (
            select(RecipeIngredientSubstitutionModel)
            .filter(RecipeIngredientSubstitutionModel.substitute_food_id.in_(merged_food_ids))
            .options(joinedload(RecipeIngredientSubstitutionModel.ingredient))
            .order_by(
                RecipeIngredientSubstitutionModel.ingredient_id,
                RecipeIngredientSubstitutionModel.position,
            )
        )

        # the recipe tier has no unique constraint to lean on, so duplicates are collapsed here,
        # keeping the first the same way the schema does when it prunes a payload
        repointed_ingredient_ids: set[int] = set()
        repointed_ids: list[UUID4] = []
        for row in self.session.execute(stmt).unique().scalars().all():
            if row.ingredient.food_id in merged_food_ids or row.ingredient_id in repointed_ingredient_ids:
                self.session.delete(row)
                continue

            repointed_ingredient_ids.add(row.ingredient_id)
            repointed_ids.append(row.id)

        # the session doesn't autoflush, and deleting the food actively loads its substitution rows
        # to cascade over them, so the repoint is written straight to the database rather than left
        # pending on the rows, where it would be read back still pointing at the old food
        if repointed_ids:
            self.session.execute(
                update(RecipeIngredientSubstitutionModel)
                .where(RecipeIngredientSubstitutionModel.id.in_(repointed_ids))
                .values(substitute_food_id=to_food)
            )

    def merge(self, from_food: UUID4, to_food: UUID4) -> IngredientFoodOut | None:
        from_model = self._get_food(from_food)
        to_model = self._get_food(to_food)

        to_model.ingredients += from_model.ingredients
        self._merge_substitutions(from_model, to_model)
        self._merge_recipe_substitutions(from_food, to_food)

        # Shopping list items reference the food directly rather than through the ingredients
        # relationship, so they have to be repointed explicitly. Without this the delete below
        # either violates a foreign key constraint or leaves the item pointing at a missing food.
        self.session.execute(
            update(ShoppingListItem).where(ShoppingListItem.food_id == from_food).values(food_id=to_food)
        )
        self.session.execute(
            update(FreezerItemModel).where(FreezerItemModel.food_id == from_food).values(food_id=to_food)
        )

        try:
            self.session.delete(from_model)
            self.session.commit()
        except Exception as e:
            self.session.rollback()
            raise e

        return self.get_one(to_food)
