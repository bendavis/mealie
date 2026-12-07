import { describe, expect, it } from "vitest";
import { formatCulinaryFraction, scaleIngredientSmart } from "../use-smart-scaling";

describe("use-smart-scaling", () => {
  it("formats culinary fractions cleanly", () => {
    expect(formatCulinaryFraction(0.5)).toBe("½");
    expect(formatCulinaryFraction(1.25)).toBe("1 ¼");
    expect(formatCulinaryFraction(2.666)).toBe("2 ⅔");
    expect(formatCulinaryFraction(3)).toBe("3");
  });

  it("upgrades tsp -> tbsp -> cup when scaling up", () => {
    const res1 = scaleIngredientSmart(1.5, "tsp", 2, "soy sauce");
    expect(res1.unit).toBe("tbsp");
    expect(res1.displayQuantity).toBe("1");
    expect(res1.wasConverted).toBe(true);

    const res2 = scaleIngredientSmart(2, "tbsp", 4, "olive oil");
    expect(res2.unit).toBe("cup");
    expect(res2.displayQuantity).toBe("½");
    expect(res2.wasConverted).toBe(true);
  });

  it("downgrades cup -> tbsp when scaling down", () => {
    const res = scaleIngredientSmart(0.5, "cup", 0.25, "heavy cream");
    expect(res.unit).toBe("tbsp");
    expect(res.displayQuantity).toBe("2");
    expect(res.wasConverted).toBe(true);
  });

  it("applies non-linear seasoning scaling for salt/spices when scaling up > 1.5x", () => {
    const res = scaleIngredientSmart(1, "tsp", 4, "kosher salt");
    expect(res.isSeasoningAdjusted).toBe(true);
    // 4^0.8 ≈ 3.03 tsp -> ~1 tbsp instead of 4 tsp
    expect(res.unit).toBe("tbsp");
    expect(res.displayQuantity).toBe("1");
  });
});
