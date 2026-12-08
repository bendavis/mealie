"""Current recipe search index interface."""

from sqlalchemy import inspect
from sqlalchemy.engine import Connection

from . import alternatives_v2, index_v1
from .index_v1 import register_sqlite, segments, terms


def install(connection: Connection) -> None:
    index_v1.install(connection)
    alternatives_v2.install(connection)


def _has_alternatives(connection: Connection) -> bool:
    inspector = inspect(connection)
    table = "recipes_ingredients_substitutions"
    return inspector.has_table(table) and any(
        column["name"] == "alternative_quantity" for column in inspector.get_columns(table)
    )


def rebuild(connection: Connection) -> None:
    if _has_alternatives(connection):
        alternatives_v2.rebuild(connection)
    else:
        index_v1.rebuild(connection)


def uninstall(connection: Connection) -> None:
    if _has_alternatives(connection):
        alternatives_v2.uninstall(connection)
    index_v1.uninstall(connection)


__all__ = ["install", "rebuild", "register_sqlite", "segments", "terms", "uninstall"]


def include_name(name: str | None, type_: str, parent_names: dict) -> bool:
    return type_ != "table" or name is None or not name.startswith("recipe_search_")
