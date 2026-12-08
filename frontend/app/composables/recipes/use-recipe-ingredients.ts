import { useFraction } from "./use-fraction";
import { useLocales } from "../use-locales";
import type { IngredientFoodCreate, IngredientUnitCreate, IngredientFoodOut, IngredientFoodSummary, IngredientUnitOut, RecipeDraft, RecipeIngredient } from "~/lib/api/types/recipe";

import type { ShoppingListIngredientAlternative } from "~/lib/api/types/household";

type IngredientWithAlternatives = RecipeIngredient & { alternatives?: ShoppingListIngredientAlternative[] };

export function ingredientAlternatives(ingredient: IngredientWithAlternatives): ShoppingListIngredientAlternative[] {
  return ingredient.alternatives ?? (ingredient.substitutions ?? []).flatMap((option) => {
    if (option.alternativeQuantity == null || !option.substituteFood) return [];
    return [{
      food: option.substituteFood,
      quantity: option.alternativeQuantity,
      unit: option.alternativeUnit,
      note: option.note,
    }];
  });
}

const { frac } = useFraction();

const FRAC_MIN_DENOM = 10;
const DECIMAL_PRECISION = 3;

export function useFoodName(food: IngredientFoodCreate | IngredientFoodOut | IngredientFoodSummary | undefined, usePlural: boolean) {
  if (!food) {
    return "";
  }

  return (usePlural ? food.pluralName || food.name : food.name) || "";
}

function useUnitName(unit: IngredientUnitCreate | IngredientUnitOut | undefined, usePlural: boolean) {
  if (!unit) {
    return "";
  }

  let returnVal = "";
  if (unit.useAbbreviation) {
    returnVal = (usePlural ? unit.pluralAbbreviation || unit.abbreviation : unit.abbreviation) || "";
  }

  if (!returnVal) {
    returnVal = (usePlural ? unit.pluralName || unit.name : unit.name) || "";
  }

  return returnVal;
}

function useRecipeLink(recipe: RecipeDraft | undefined, groupSlug: string | undefined): string | undefined {
  if (!(recipe && recipe.slug && recipe.name && groupSlug)) {
    return undefined;
  }

  return `<a href="/g/${encodeURIComponent(groupSlug)}/r/${encodeURIComponent(recipe.slug)}">${recipe.name}</a>`;
}

type ParsedIngredientText = {
  quantity?: string;
  unit?: string;
  name?: string;
  note?: string;

  /**
   * If the ingredient is a linked recipe, an HTML link to the referenced recipe, otherwise undefined.
   */
  recipeLink?: string;
};

function shouldUsePluralFood(quantity: number, hasUnit: boolean, pluralFoodHandling: string): boolean {
  if (quantity && quantity <= 1) {
    return false;
  }

  switch (pluralFoodHandling) {
    case "always":
      return true;
    case "without-unit":
      return !(quantity && hasUnit);
    case "never":
      return false;

    default:
      // same as without-unit
      return !(quantity && hasUnit);
  }
}

/**
 * The current locale's food pluralization rule, applied to one ingredient line. Anything that
 * renders a food in place of that line's food -- a substitution, above all -- inflects with it,
 * so the rule lives here rather than inside the text parser alone.
 */
export function useFoodPlurality() {
  const { locales, locale } = useLocales();

  function shouldPluralizeFood(ingredient: RecipeIngredient, scale = 1): boolean {
    const pluralFoodHandling = locales.find(lc => lc.value === locale.value)?.pluralFoodHandling || "without-unit";
    return shouldUsePluralFood((ingredient.quantity || 0) * scale, !!ingredient.unit, pluralFoodHandling);
  }

  return { shouldPluralizeFood };
}

export function useIngredientTextParser() {
  const { shouldPluralizeFood } = useFoodPlurality();
  const { i18n } = useLocales();

  function useParsedIngredientText(ingredient: RecipeIngredient, scale = 1, includeFormating = true, groupSlug?: string): ParsedIngredientText {
    const { quantity, food, unit, note, referencedRecipe } = ingredient;
    const usePluralUnit = quantity !== undefined && ((quantity || 0) * scale > 1 || (quantity || 0) * scale === 0);
    const usePluralFood = shouldPluralizeFood(ingredient, scale);

    let returnQty = "";

    // casting to number is required as sometimes quantity is a string
    if (quantity && Number(quantity) !== 0) {
      const scaledQuantity = Number((quantity * scale));

      if (unit && !unit.fraction) {
        const minVal = 10 ** -DECIMAL_PRECISION;
        returnQty = scaledQuantity >= minVal
          ? Number(scaledQuantity.toPrecision(DECIMAL_PRECISION)).toString()
          : `< ${minVal}`;
      }
      else {
        const minVal = 1 / FRAC_MIN_DENOM;
        const isUnderMinVal = !(scaledQuantity >= minVal);

        const fraction = !isUnderMinVal ? frac(scaledQuantity, FRAC_MIN_DENOM, true) : [0, 1, FRAC_MIN_DENOM];
        if (fraction[0] !== undefined && fraction[0] > 0) {
          returnQty += fraction[0];
        }

        if (fraction[1] > 0) {
          returnQty += includeFormating
            ? `<sup>${fraction[1]}</sup><span>&frasl;</span><sub>${fraction[2]}</sub>`
            : ` ${fraction[1]}/${fraction[2]}`;
        }

        if (isUnderMinVal) {
          returnQty = `< ${returnQty}`;
        }
      }
    }

    const unitName = useUnitName(unit || undefined, usePluralUnit);
    const ingName = referencedRecipe ? referencedRecipe.name || "" : useFoodName(food || undefined, usePluralFood);

    return {
      quantity: returnQty || undefined,
      unit: unitName && quantity ? unitName : undefined,
      name: ingName || undefined,
      note: note || undefined,
      recipeLink: useRecipeLink(referencedRecipe || undefined, groupSlug),
    };
  };

  function formatAlternatives(ingredient: IngredientWithAlternatives, scale = 1, includeFormatting = true): string {
    const separator = ` ${i18n?.t("login.or") ?? "or"} `;
    return ingredientAlternatives(ingredient).map((alternative) => {
      const { quantity, unit, name, note } = useParsedIngredientText(alternative, scale, includeFormatting);
      return [quantity, unit, name, note].filter(Boolean).join(" ");
    }).join(separator);
  }

  function parseIngredientText(
    ingredient: IngredientWithAlternatives, scale = 1, includeFormatting = true, includeNote = true,
  ): string {
    const { quantity, unit, name, note } = useParsedIngredientText(ingredient, scale, includeFormatting);
    const alternatives = formatAlternatives(ingredient, scale, includeFormatting);
    const primary = [quantity, unit, name].filter(Boolean).join(" ");
    const options = alternatives ? `${primary} ${i18n?.t("login.or") ?? "or"} ${alternatives}` : primary;
    return [options, includeNote ? note : undefined].filter(Boolean).join(" ").replace(/ {2,}/g, " ").trim();
  }

  function ingredientToParserString(ingredient: RecipeIngredient): string {
    if (ingredient.originalText) {
      return ingredient.originalText;
    }

    // If the ingredient has no unit and no food, it's unparsed — the note
    // contains the full ingredient text. Using parseIngredientText would
    // incorrectly prepend the quantity (e.g. "1 1/2 cup apples").
    if (!ingredient.unit && !ingredient.food) {
      return ingredient.note || "";
    }

    const { quantity, unit, name, note } = useParsedIngredientText(ingredient, 1, false);
    return [quantity, unit, name, note].filter(Boolean).join(" ").replace(/ {2,}/g, " ").trim();
  }

  return {
    useParsedIngredientText,
    parseIngredientText,
    formatAlternatives,
    ingredientToParserString,
  };
}
