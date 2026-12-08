"""Search projections for measured and unmeasured ingredient alternatives."""

from sqlalchemy.engine import Connection

from . import index_v1

_SELECT = """
    SELECT 'alternative:' || CAST(s.id AS TEXT), CAST(i.recipe_id AS TEXT), 2,
           recipe_search_normalize(f.name)
    FROM recipes_ingredients_substitutions s
    JOIN recipes_ingredients i ON i.id = s.ingredient_id
    JOIN ingredient_foods f ON f.id = s.substitute_food_id
    WHERE s.alternative_quantity IS NOT NULL
"""
_TABLE = "recipes_ingredients_substitutions"


def _install_triggers(connection: Connection, specs: list[tuple[str, str, str]]) -> None:
    if connection.dialect.name == "sqlite":
        index_v1._sqlite_source_triggers(connection, specs)
    else:
        index_v1._postgres_source_triggers(connection, specs)


def install(connection: Connection) -> None:
    food = next(spec for spec in index_v1._source_trigger_specs() if spec[0] == "ingredient_foods")
    table, delete, insert = food
    option_keys = (
        "SELECT 'alternative:'||CAST(id AS TEXT) FROM recipes_ingredients_substitutions "
        "WHERE substitute_food_id={record}.id"
    )
    project = "INSERT INTO recipe_search_segments(key, recipe_id, field, content) " + _SELECT

    index_v1._drop_source_triggers(connection, [table])
    _install_triggers(
        connection,
        [
            (_TABLE, "key='alternative:'||CAST({record}.id AS TEXT)", project + " AND s.id=new.id;"),
            (table, f"{delete} OR key IN ({option_keys})", insert + project + " AND f.id=new.id;"),
        ],
    )
    connection.exec_driver_sql(project)


def uninstall(connection: Connection) -> None:
    index_v1._drop_source_triggers(connection, [_TABLE, "ingredient_foods"])
    _install_triggers(connection, [spec for spec in index_v1._source_trigger_specs() if spec[0] == "ingredient_foods"])
    connection.exec_driver_sql("DELETE FROM recipe_search_segments WHERE substr(key, 1, 12) = 'alternative:'")


def rebuild(connection: Connection) -> None:
    if connection.dialect.name == "postgresql":
        connection.exec_driver_sql(
            "LOCK TABLE recipes, recipes_ingredients, ingredient_foods, recipes_ingredients_substitutions "
            "IN SHARE ROW EXCLUSIVE MODE"
        )
    index_v1.rebuild(connection)
    connection.exec_driver_sql("INSERT INTO recipe_search_segments (key, recipe_id, field, content) " + _SELECT)
