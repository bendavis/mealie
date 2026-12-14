from typing import Annotated, Any

from mcp.server.mcpserver import MCPServer
from mcp.types import ToolAnnotations
from pydantic import BaseModel, Field

from mealie.schema.household.pantry import Barcode
from mealie.services.household_services.open_food_facts import PRODUCTS_TOOL, OpenFoodFactsService

FOOD_MCP_NAME = "openfoodfacts"
FOOD_MCP_PATH = "/open-food-facts"
food_mcp = MCPServer("Open Food Facts")
food_mcp.streamable_http_app(streamable_http_path=FOOD_MCP_PATH, stateless_http=True, json_response=True)


class ProductLookup(BaseModel):
    query: str | None = Field(None, description="Product name or brand.")
    barcode: Barcode | None = Field(None, description="Exact barcode with leading zeros.")
    category: str | None = Field(None, description="Exact Open Food Facts category tag for a name search.")


@food_mcp.tool(
    name=PRODUCTS_TOOL,
    title="Look Up Open Food Facts Products",
    description=(
        "Get product labels, ingredients, nutrition, and dated US price observations. "
        "Provide exactly one of items (names, brands, or barcodes), barcodes (exact matches), "
        "or category (an exact Open Prices category tag). Batch lookups in one call."
    ),
    annotations=ToolAnnotations(read_only_hint=True, destructive_hint=False, open_world_hint=True),
)
async def get_products(
    items: Annotated[list[ProductLookup] | None, Field(min_length=1, max_length=25)] = None,
    barcodes: Annotated[list[Barcode] | None, Field(min_length=1, max_length=25)] = None,
    category: str | None = None,
    matches_per_query: Annotated[int | None, Field(ge=1, le=5)] = None,
    prices_per_product: Annotated[
        int | None, Field(ge=0, le=10, description="Use 0 for product label data only.")
    ] = None,
    currency: str | None = None,
    place: Annotated[str | None, Field(description="City for price observations.")] = None,
    since: Annotated[str | None, Field(description="Earliest observation date, YYYY-MM-DD.")] = None,
    limit: Annotated[int | None, Field(ge=1, le=50, description="Category results per page.")] = None,
    offset: Annotated[int | None, Field(ge=0, le=1000, description="Category results to skip.")] = None,
) -> dict[str, Any]:
    arguments = {
        "items": [item.model_dump(exclude_none=True) for item in items] if items else None,
        "barcodes": barcodes,
        "category": category,
        "matches_per_query": matches_per_query,
        "prices_per_product": prices_per_product,
        "currency": currency,
        "place": place,
        "since": since,
        "limit": limit,
        "offset": offset,
    }
    return await OpenFoodFactsService.get_products(
        {key: value for key, value in arguments.items() if value is not None}
    )
