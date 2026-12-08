import base64
import re
from collections import Counter
from datetime import UTC, datetime, timedelta
from uuid import UUID

import httpx

from mealie.repos.repository_factory import AllRepositories
from mealie.schema.ai.mise_ai import (
    AiChatRequest,
    AiChatResponse,
    AiToolExecution,
    IngredientNutritionCostItem,
    OrganizeFixItem,
    RecipeGenerateImageOut,
    RecipeNutritionCostOut,
    RecipeOrganizeOut,
    RecipeTwistOut,
    SmartFillOut,
    SmartFillSuggestion,
    StepIngredientLinkPreview,
)
from mealie.schema.household.group_shopping_list import ShoppingListItemCreate
from mealie.schema.recipe.recipe import RecipeOut
from mealie.services._base_service import BaseService
from mealie.services.recipe.recipe_data_service import RecipeDataService

UNIT_PREFIX_RE = re.compile(
    r"^(pinch|dash|clove|cloves|bunch|bunches|tbsp|tsp|cup|cups|oz|lb|lbs|g|kg|ml|l|can|cans|slice|slices)\s+(?:of\s+)?(.+)$",
    re.IGNORECASE,
)
TIME_RANGE_RE = re.compile(r"(\d+)(?:\s*[–-]\s*(\d+))?\s*(min|minute|minutes|hr|hour|hours)\b", re.IGNORECASE)

KNOWN_UNIT_COSTS: dict[str, tuple[int, float, float, float, float]] = {
    # keyword -> (kcal, protein_g, carbs_g, fat_g, cost_usd_per_serving)
    "salmon": (240, 26.0, 0.0, 14.0, 3.25),
    "chicken": (220, 28.0, 0.0, 11.0, 2.15),
    "beef": (260, 24.0, 0.0, 18.0, 2.65),
    "steak": (290, 27.0, 0.0, 20.0, 4.50),
    "pork": (240, 23.0, 0.0, 16.0, 1.95),
    "shrimp": (120, 23.0, 1.0, 2.0, 3.10),
    "pasta": (210, 7.5, 42.0, 1.2, 0.65),
    "spaghetti": (210, 7.5, 42.0, 1.2, 0.65),
    "rice": (190, 4.0, 42.0, 0.5, 0.40),
    "flour": (150, 4.5, 31.0, 0.5, 0.25),
    "cheese": (130, 8.5, 1.0, 10.5, 1.10),
    "pecorino": (135, 9.0, 1.0, 10.5, 1.35),
    "parmesan": (130, 10.0, 1.0, 9.0, 1.25),
    "butter": (100, 0.1, 0.0, 11.5, 0.45),
    "oil": (120, 0.0, 0.0, 14.0, 0.35),
    "miso": (35, 2.0, 4.5, 1.0, 0.55),
    "tomato": (35, 1.5, 7.5, 0.3, 0.70),
    "broccolini": (45, 3.5, 7.0, 0.5, 1.15),
    "broccoli": (45, 3.5, 7.0, 0.5, 0.85),
    "potato": (130, 3.0, 30.0, 0.2, 0.60),
    "chickpea": (140, 7.5, 23.0, 2.2, 0.55),
    "garlic": (12, 0.5, 2.5, 0.0, 0.15),
    "onion": (35, 1.0, 8.0, 0.1, 0.30),
    "basil": (5, 0.4, 0.6, 0.1, 0.55),
}


class MiseAiService(BaseService):
    def __init__(self, group_id: UUID, household_id: UUID, user_id: UUID, repos: AllRepositories):
        self.group_id = group_id
        self.household_id = household_id
        self.user_id = user_id
        self.repos = repos
        super().__init__()

    def _get_recipe(self, slug: str) -> RecipeOut | None:
        return self.repos.recipes.get_one(slug, "slug")

    def compute_nutrition_and_cost(self, recipe: RecipeOut) -> RecipeNutritionCostOut:
        servings = max(1, int(recipe.recipe_servings or 4))
        breakdown: list[IngredientNutritionCostItem] = []

        for ing in recipe.recipe_ingredient or []:
            label = ing.display or ing.note or (ing.food.name if ing.food else "")
            low = label.lower()
            matched = next((vals for kw, vals in KNOWN_UNIT_COSTS.items() if kw in low), None)
            if matched:
                kcal, p, c, f, cost = matched
            else:
                kcal, p, c, f, cost = (45, 1.5, 6.0, 1.5, 0.50)

            breakdown.append(
                IngredientNutritionCostItem(
                    ingredient=label.strip() or "Ingredient",
                    calories=kcal,
                    protein_g=round(p, 1),
                    carbs_g=round(c, 1),
                    fat_g=round(f, 1),
                    estimated_cost_usd=round(cost, 2),
                )
            )

        total_kcal = sum(i.calories for i in breakdown)
        total_p = round(sum(i.protein_g for i in breakdown), 1)
        total_c = round(sum(i.carbs_g for i in breakdown), 1)
        total_f = round(sum(i.fat_g for i in breakdown), 1)
        cost_per_serving = round(sum(i.estimated_cost_usd for i in breakdown), 2)

        return RecipeNutritionCostOut(
            servings=servings,
            calories_per_serving=total_kcal,
            protein_g=total_p,
            carbs_g=total_c,
            fat_g=total_f,
            estimated_cost_per_serving_usd=cost_per_serving,
            estimated_total_cost_usd=round(cost_per_serving * servings, 2),
            breakdown=breakdown,
        )

    def twist_recipe(self, recipe: RecipeOut, prompt: str) -> RecipeTwistOut:
        low = prompt.lower()
        if "acid" in low or "citrus" in low or "yuzu" in low or "lemon" in low or "orange" in low:
            return RecipeTwistOut(
                suggested_title=f"{recipe.name} (Bright Citrus Twist)",
                added_ingredients=["2 tbsp fresh yuzu or blood orange juice", "1 tsp citrus zest"],
                added_steps=[
                    "Finish off the heat with fresh yuzu or blood orange juice and zest right before serving."
                ],
                notes="Adds bright acidity to balance rich savory flavors.",
            )
        if "spic" in low or "chili" in low or "heat" in low:
            return RecipeTwistOut(
                suggested_title=f"Spicy {recipe.name}",
                added_ingredients=["2 tbsp Sichuan chili crisp", "1 tsp red pepper flakes"],
                added_steps=[
                    "Drizzle Sichuan chili crisp and toasted aromatics over the finished dish before serving."
                ],
                notes="Layers crunchy, aromatic heat without overpowering the base dish.",
            )
        if "veg" in low or "tofu" in low or "meatless" in low:
            return RecipeTwistOut(
                suggested_title=f"Vegetarian {recipe.name}",
                added_ingredients=["14 oz extra-firm tofu, pressed & cubed", "1 tbsp cornstarch"],
                added_steps=[
                    "Toss pressed tofu in cornstarch and roast until golden crisp before combining with the sauce."
                ],
                notes="Swaps primary animal protein for crisp, sauce-ready tofu.",
            )
        return RecipeTwistOut(
            suggested_title=f"{recipe.name} (Custom Twist)",
            added_ingredients=[f"Custom addition based on: {prompt}"],
            added_steps=[f"Incorporate twist adjustment: {prompt}"],
            notes="Preview generated — save as a new forked recipe or apply to the original.",
        )

    def organize_recipe(self, recipe: RecipeOut, apply: bool = False) -> RecipeOrganizeOut:
        fixes: list[OrganizeFixItem] = []
        ings = recipe.recipe_ingredient or []

        for ing in ings:
            raw_food = (ing.food.name if ing.food else "") or ing.note or ing.display or ""
            if not ing.unit and raw_food:
                m = UNIT_PREFIX_RE.match(raw_food.strip())
                if m:
                    fixes.append(
                        OrganizeFixItem(
                            original=raw_food.strip(),
                            normalized_quantity=ing.quantity or 1.0,
                            normalized_unit=m.group(1).lower(),
                            normalized_food=m.group(2).strip().title(),
                            reason="Split embedded unit prefix from food name",
                        )
                    )

        step_links: list[StepIngredientLinkPreview] = []
        for s_idx, step in enumerate(recipe.recipe_instructions or []):
            text_low = (step.text or "").lower()
            matched_ing_indices: list[int] = []
            for i_idx, ing in enumerate(ings):
                name = ((ing.food.name if ing.food else "") or ing.note or "").lower()
                tokens = [tok for tok in re.split(r"[\s,]+", name) if len(tok) >= 4]
                if any(tok in text_low for tok in tokens):
                    matched_ing_indices.append(i_idx)

            duration_sec: int | None = None
            tm = TIME_RANGE_RE.search(text_low)
            if tm:
                lo = int(tm.group(1))
                hi = int(tm.group(2)) if tm.group(2) else lo
                avg = (lo + hi) / 2
                unit = tm.group(3).lower()
                duration_sec = int(avg * 3600) if unit.startswith("h") else int(avg * 60)

            step_links.append(
                StepIngredientLinkPreview(
                    step_index=s_idx,
                    ingredient_indices=matched_ing_indices,
                    detected_duration_seconds=duration_sec,
                )
            )

        return RecipeOrganizeOut(fixes=fixes, step_links=step_links, applied=apply)

    def smart_fill_mealplan(self) -> SmartFillOut:
        today = datetime.now(UTC).date()
        end = today + timedelta(days=6)
        plans = self.repos.meals.get_all()
        upcoming = [p for p in plans if p.date and today <= p.date <= end]
        planned_dates = {p.date for p in upcoming}
        planned_recipe_ids = {p.recipe_id for p in upcoming if p.recipe_id}

        # Collect foods used in current week's planned recipes
        food_counter: Counter[str] = Counter()
        for p in upcoming:
            if p.recipe_id:
                rec = self.repos.recipes.get_one(p.recipe_id, "id")
                if rec and rec.recipe_ingredient:
                    for ing in rec.recipe_ingredient:
                        if ing.food and ing.food.name:
                            food_counter[ing.food.name.lower()] += 1

        detected_leftovers = [name.title() for name, cnt in food_counter.items() if cnt == 1][:5]
        open_dates = [today + timedelta(days=d) for d in range(7) if (today + timedelta(days=d)) not in planned_dates]

        all_recipes = self.repos.recipes.get_all()[:50]
        scored: list[tuple[int, list[str], RecipeOut]] = []
        leftover_set = {x.lower() for x in detected_leftovers}
        for summary in all_recipes:
            if summary.id in planned_recipe_ids:
                continue
            full_rec = self.repos.recipes.get_one(summary.id, "id")
            if not full_rec:
                continue
            rec_foods = {
                ing.food.name.lower() for ing in (full_rec.recipe_ingredient or []) if ing.food and ing.food.name
            }
            overlap = sorted(leftover_set & rec_foods)
            if overlap or not leftover_set:
                score = min(98, 65 + len(overlap) * 14)
                scored.append((score, [x.title() for x in overlap], full_rec))

        scored.sort(key=lambda t: -t[0])
        suggestions: list[SmartFillSuggestion] = []
        for target_d, (score, overlap, rec) in zip(open_dates, scored[:3], strict=False):
            suggestions.append(
                SmartFillSuggestion(
                    target_date=target_d,
                    recipe_id=rec.id,
                    recipe_slug=rec.slug,
                    recipe_name=rec.name,
                    reused_ingredients=overlap,
                    match_score=score,
                    estimated_savings_usd=round(max(4.5, len(overlap) * 4.75), 2),
                )
            )

        return SmartFillOut(detected_leftovers=detected_leftovers, suggestions=suggestions)

    async def generate_recipe_image(self, recipe: RecipeOut, style: str = "editorial") -> RecipeGenerateImageOut:
        group = self.repos.groups.get_one(self.group_id)
        providers = (group.ai_provider_settings.providers if group and group.ai_provider_settings else []) or []
        openai_provider = next((p for p in providers if p.api_key), None)
        if not openai_provider or not openai_provider.api_key:
            raise ValueError("No AI provider API key is configured in Group Settings.")

        top_ings = ", ".join(
            (ing.food.name if ing.food else ing.note or "")
            for ing in (recipe.recipe_ingredient or [])[:5]
            if (ing.food and ing.food.name) or ing.note
        )
        style_desc = {
            "editorial": "clean overhead food magazine photography, natural soft lighting, ceramic plate",
            "moody": "dark moody cast-iron kitchen photography, warm directional side lighting",
            "daylight": "bright airy daylight kitchen photography, fresh herbs, crisp focus",
        }.get(style, "clean overhead food photography")
        prompt = f"Appetizing plated dish of {recipe.name} featuring {top_ings}. {style_desc}. No text or watermarks."

        base_url = (openai_provider.base_url or "https://api.openai.com/v1").rstrip("/")
        async with httpx.AsyncClient(timeout=60.0) as client:
            resp = await client.post(
                f"{base_url}/images/generations",
                headers={"Authorization": f"Bearer {openai_provider.api_key}"},
                json={"model": "gpt-image-1", "prompt": prompt, "size": "1024x1024"},
            )
            resp.raise_for_status()
            data = resp.json()
            item = (data.get("data") or [{}])[0]
            if item.get("b64_json"):
                img_bytes = base64.b64decode(item["b64_json"])
            elif item.get("url"):
                img_resp = await client.get(item["url"])
                img_resp.raise_for_status()
                img_bytes = img_resp.content
            else:
                raise ValueError("Image generation API returned no image payload.")

        data_service = RecipeDataService(recipe.id)
        data_service.write_image(img_bytes, extension="png")
        return RecipeGenerateImageOut(recipe_slug=recipe.slug, prompt_used=prompt, image_updated=True)

    async def _call_byok_llm(self, system_prompt: str, user_prompt: str) -> str | None:
        """Calls the group's configured OpenAI-compatible BYOK AIProvider if available."""
        group = self.repos.groups.get_one(self.group_id)
        providers = (group.ai_provider_settings.providers if group and group.ai_provider_settings else []) or []
        provider = next((p for p in providers if p.api_key or p.base_url), None)
        if not provider:
            return None
        base_url = (provider.base_url or "https://api.openai.com/v1").rstrip("/")
        model = getattr(provider, "model", None) or "gpt-4o-mini"
        headers: dict[str, str] = {"Content-Type": "application/json"}
        if provider.api_key:
            headers["Authorization"] = f"Bearer {provider.api_key}"
        try:
            async with httpx.AsyncClient(timeout=25.0) as client:
                resp = await client.post(
                    f"{base_url}/chat/completions",
                    headers=headers,
                    json={
                        "model": model,
                        "messages": [
                            {"role": "system", "content": system_prompt},
                            {"role": "user", "content": user_prompt},
                        ],
                        "temperature": 0.4,
                    },
                )
                if resp.status_code != 200:
                    return None
                data = resp.json()
                return (data.get("choices") or [{}])[0].get("message", {}).get("content")
        except Exception:
            return None

    async def chat(self, req: AiChatRequest) -> AiChatResponse:
        low = req.message.lower()
        tools_used: list[AiToolExecution] = []

        # 1. Context-aware "Add to [store] list"
        if "add" in low and ("list" in low or "heb" in low or "costco" in low or "store" in low):
            lists = self.repos.group_shopping_lists.get_all()
            target = next((sl for sl in lists if sl.name and sl.name.lower() in low), lists[0] if lists else None)
            recipe = self._get_recipe(req.context.recipe_slug) if req.context.recipe_slug else None
            if target and recipe:
                added = 0
                for ing in recipe.recipe_ingredient or []:
                    self.repos.group_shopping_list_items.create(
                        ShoppingListItemCreate(
                            shopping_list_id=target.id,
                            note=ing.display or ing.note or (ing.food.name if ing.food else ""),
                            quantity=ing.quantity or 1.0,
                        )
                    )
                    added += 1
                tools_used.append(
                    AiToolExecution(
                        tool="update_shopping_list",
                        summary=f"Added {added} items from {recipe.name} to {target.name}",
                    )
                )
                return AiChatResponse(
                    reply=f"Added {added} ingredients from **{recipe.name}** to **{target.name}**.",
                    tools_used=tools_used,
                    mutated=True,
                    navigate_to=f"/shopping-lists/{target.id}",
                )

        # 2. Cross-list meats / shopping query
        if any(k in low for k in ("meat", "seafood", "shopping", "buy", "expir")):
            lists = self.repos.group_shopping_lists.get_all()
            lines: list[str] = []
            for sl in lists:
                unchecked = [it for it in (sl.list_items or []) if not it.checked]
                if "meat" in low or "seafood" in low:
                    unchecked = [
                        it
                        for it in unchecked
                        if any(
                            w in ((it.food.name if it.food else "") + " " + (it.note or "")).lower()
                            for w in (
                                "chicken",
                                "beef",
                                "salmon",
                                "pork",
                                "steak",
                                "sausage",
                                "bacon",
                                "shrimp",
                                "fish",
                            )
                        )
                    ]
                for it in unchecked:
                    label = (it.food.name if it.food else None) or it.note or "Item"
                    lines.append(f"- **{label}** ({sl.name})")
            tools_used.append(AiToolExecution(tool="read_shopping_lists", summary=f"Scanned {len(lists)} lists"))
            reply = (
                f"Found {len(lines)} matching items across your {len(lists)} shopping lists:\n" + "\n".join(lines[:12])
                if lines
                else "No matching unchecked items across your shopping lists."
            )
            return AiChatResponse(reply=reply, tools_used=tools_used)

        # 3. Nutrition / cost on active screen recipe
        if (
            any(k in low for k in ("nutri", "calor", "macro", "cost", "price", "facts", "label"))
            and req.context.recipe_slug
        ):
            recipe = self._get_recipe(req.context.recipe_slug)
            if recipe:
                res = self.compute_nutrition_and_cost(recipe)
                tools_used.append(AiToolExecution(tool="compute_nutrition", summary=f"Analyzed {recipe.name}"))
                return AiChatResponse(
                    reply=(
                        f"{recipe.name} (~{res.servings} servings)\n"
                        f"• Calories: {res.calories_per_serving} kcal / serving\n"
                        f"• Protein: {res.protein_g}g | Carbs: {res.carbs_g}g | Fat: {res.fat_g}g\n"
                        f"• Est. Cost: ${res.estimated_cost_per_serving_usd:.2f}/serving "
                        f"(${res.estimated_total_cost_usd:.2f} total)"
                    ),
                    tools_used=tools_used,
                )

        # 4. General recipe search + live BYOK LLM completion when configured
        all_recipes = self.repos.recipes.get_all()
        matches = [r for r in all_recipes if any(tok in (r.name or "").lower() for tok in low.split() if len(tok) > 3)]
        tools_used.append(AiToolExecution(tool="search_recipes", summary=f"Searched {len(all_recipes)} recipes"))

        # Build compact scoped kitchen snapshot (including full active recipe ingredients!) for BYOK LLM
        recipe_names = ", ".join(r.name for r in all_recipes[:20] if r.name)
        active_recipe = self._get_recipe(req.context.recipe_slug) if req.context.recipe_slug else None
        active_ctx = ""
        if active_recipe:
            ing_lines = [
                ing.display or ing.note or (ing.food.name if ing.food else "")
                for ing in (active_recipe.recipe_ingredient or [])
            ]
            ing_text = "; ".join(line for line in ing_lines if line)[:1500]
            active_ctx = (
                f"Active recipe on screen: {active_recipe.name} "
                f"(yield: {active_recipe.recipe_yield or active_recipe.recipe_servings or '4 servings'}). "
                f"Ingredients: {ing_text}."
            )
        llm_reply = await self._call_byok_llm(
            system_prompt=(
                "You are Mise, a concise, practical kitchen assistant for a self-hosted Mealie recipe library. "
                f"Current view: {req.context.view}. {active_ctx} "
                f"Sample recipes in user's library: {recipe_names or 'none yet'}."
            ),
            user_prompt=req.message,
        )
        if llm_reply:
            return AiChatResponse(reply=llm_reply, tools_used=tools_used)

        if matches:
            listed = ", ".join(r.name for r in matches[:5] if r.name)
            return AiChatResponse(reply=f"Matching recipes in your library: {listed}.", tools_used=tools_used)

        return AiChatResponse(
            reply=(
                f"No AI provider API key is configured in Group Settings yet (watching: {req.context.view}). "
                "Add an OpenAI / OpenRouter / Ollama provider in Group Settings → AI Providers for full LLM chat, "
                "or try local commands like “Estimate nutrition & cost”, “What meats are on my shopping lists?”, "
                "or “Add this to Groceries list”."
            ),
            tools_used=tools_used,
        )
