export interface ScaledQuantity {
  quantity: number;
  displayQuantity: string;
  unit: string | null;
  wasConverted: boolean;
  isSeasoningAdjusted: boolean;
}

const SEASONING_KEYWORDS = [
  "salt",
  "pepper",
  "cayenne",
  "chili",
  "paprika",
  "cumin",
  "cinnamon",
  "nutmeg",
  "clove",
  "garam masala",
  "curry powder",
  "red pepper flake",
  "baking soda",
  "baking powder",
];

const FRACTIONS: Array<[number, string]> = [
  [0.125, "⅛"],
  [0.25, "¼"],
  [1 / 3, "⅓"],
  [0.375, "⅜"],
  [0.5, "½"],
  [0.625, "⅝"],
  [2 / 3, "⅔"],
  [0.75, "¾"],
  [0.875, "⅞"],
];

export function formatCulinaryFraction(value: number): string {
  if (!Number.isFinite(value) || value <= 0) return "0";
  const whole = Math.floor(value);
  const rem = value - whole;

  if (rem < 0.06) {
    return whole === 0 ? "⅛" : String(whole);
  }
  if (rem > 0.94) {
    return String(whole + 1);
  }

  let bestFrac = "";
  let bestDiff = Infinity;
  for (const [num, glyph] of FRACTIONS) {
    const diff = Math.abs(rem - num);
    if (diff < bestDiff) {
      bestDiff = diff;
      bestFrac = glyph;
    }
  }

  if (bestDiff <= 0.08) {
    return whole > 0 ? `${whole} ${bestFrac}` : bestFrac;
  }

  return Number(value.toFixed(1)).toString();
}

function isSeasoning(foodName?: string | null): boolean {
  if (!foodName) return false;
  const lower = foodName.toLowerCase();
  return SEASONING_KEYWORDS.some(kw => lower.includes(kw));
}

function normalizeUnit(unit?: string | null): string {
  if (!unit) return "";
  const u = unit.trim().toLowerCase().replace(/\.$/, "");
  if (["teaspoon", "teaspoons", "tsp", "tsps"].includes(u)) return "tsp";
  if (["tablespoon", "tablespoons", "tbsp", "tbsps", "tbs"].includes(u)) return "tbsp";
  if (["cup", "cups", "c"].includes(u)) return "cup";
  if (["ounce", "ounces", "oz"].includes(u)) return "oz";
  if (["pound", "pounds", "lb", "lbs"].includes(u)) return "lb";
  if (["milliliter", "milliliters", "ml"].includes(u)) return "ml";
  if (["liter", "liters", "l"].includes(u)) return "l";
  if (["gram", "grams", "g"].includes(u)) return "g";
  if (["kilogram", "kilograms", "kg"].includes(u)) return "kg";
  return unit.trim();
}

export function scaleIngredientSmart(
  quantity: number | null | undefined,
  unit: string | null | undefined,
  factor: number,
  foodName?: string | null,
): ScaledQuantity {
  if (quantity == null || !Number.isFinite(quantity) || quantity <= 0) {
    return {
      quantity: 0,
      displayQuantity: "",
      unit: unit || null,
      wasConverted: false,
      isSeasoningAdjusted: false,
    };
  }

  const seasoningAdjusted = isSeasoning(foodName) && factor > 1.5;
  const effectiveFactor = seasoningAdjusted ? Math.pow(factor, 0.8) : factor;
  let qty = quantity * effectiveFactor;
  let currentUnit = normalizeUnit(unit);
  let wasConverted = false;

  // Volume US conversions: tsp <-> tbsp <-> cup
  if (currentUnit === "tsp" && qty >= 3) {
    qty = qty / 3;
    currentUnit = "tbsp";
    wasConverted = true;
  }
  if (currentUnit === "tbsp" && qty >= 4) {
    qty = qty / 16;
    currentUnit = "cup";
    wasConverted = true;
  }
  else if (currentUnit === "tbsp" && qty < 0.5) {
    qty = qty * 3;
    currentUnit = "tsp";
    wasConverted = true;
  }
  if (currentUnit === "cup" && qty < 0.25) {
    qty = qty * 16;
    currentUnit = "tbsp";
    wasConverted = true;
    if (qty < 1) {
      qty = qty * 3;
      currentUnit = "tsp";
    }
  }

  // Weight US conversions: oz <-> lb
  if (currentUnit === "oz" && qty >= 16) {
    qty = qty / 16;
    currentUnit = "lb";
    wasConverted = true;
  }
  else if (currentUnit === "lb" && qty < 0.25) {
    qty = qty * 16;
    currentUnit = "oz";
    wasConverted = true;
  }

  // Metric conversions: ml <-> l, g <-> kg
  if (currentUnit === "ml" && qty >= 1000) {
    qty = qty / 1000;
    currentUnit = "l";
    wasConverted = true;
  }
  else if (currentUnit === "l" && qty < 0.5) {
    qty = qty * 1000;
    currentUnit = "ml";
    wasConverted = true;
  }
  if (currentUnit === "g" && qty >= 1000) {
    qty = qty / 1000;
    currentUnit = "kg";
    wasConverted = true;
  }
  else if (currentUnit === "kg" && qty < 0.25) {
    qty = qty * 1000;
    currentUnit = "g";
    wasConverted = true;
  }

  return {
    quantity: Number(qty.toFixed(3)),
    displayQuantity: formatCulinaryFraction(qty),
    unit: currentUnit || unit || null,
    wasConverted,
    isSeasoningAdjusted: seasoningAdjusted,
  };
}

export const PEOPLE_PRESETS = [1, 2, 4, 8] as const;
