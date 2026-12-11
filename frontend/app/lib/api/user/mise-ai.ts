import type { AiChatResponse, AiChatState } from "~/lib/api/types/ai";

export interface AiScreenContext {
  view?: string;
  routeName?: string;
  recipeSlug?: string;
  shoppingListId?: string;
}

export interface RecipeNutritionCostOut {
  caloriesPerServing: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
  estimatedCostPerServingUsd: number;
  estimatedTotalCostUsd: number;
  breakdown: Array<{
    name: string;
    calories: number;
    proteinG: number;
    estimatedCostUsd: number;
  }>;
}

export interface RecipeTwistOut {
  suggestedTitle: string;
  addedIngredients: string[];
  addedSteps: string[];
  notes: string;
}

export interface RecipeOrganizeOut {
  fixes: Array<{
    original: string;
    normalizedQuantity?: number | null;
    normalizedUnit?: string | null;
    normalizedFood: string;
    reason: string;
  }>;
  stepLinks: Array<{
    stepIndex: number;
    ingredientIndices: number[];
    detectedDurationSeconds?: number | null;
  }>;
  applied: boolean;
}

export interface SmartFillOut {
  detectedLeftovers: string[];
  suggestions: Array<{
    targetDate: string;
    recipeId: string;
    recipeSlug: string;
    recipeName: string;
    reusedIngredients: string[];
    matchScore: number;
    estimatedSavingsUsd: number;
  }>;
}

export function useMiseAiApi() {
  const auth = useMealieAuth();

  function headers() {
    return auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  }

  return {
    chatState() {
      return $fetch<AiChatState>("/api/ai/chat", { headers: headers() });
    },
    resetChat() {
      return $fetch("/api/ai/chat", { method: "DELETE", headers: headers() });
    },
    answerChatPermission(id: string, allow: boolean) {
      return $fetch(`/api/ai/chat/permissions/${encodeURIComponent(id)}`, {
        method: "POST",
        body: { allow },
        headers: headers(),
      });
    },
    chat(message: string, screenContext?: AiScreenContext, images: File[] = []) {
      const payload = {
        message,
        context: {
          view: screenContext?.view || screenContext?.routeName || "recipes",
          recipeSlug: screenContext?.recipeSlug || null,
          shoppingListId: screenContext?.shoppingListId || null,
        },
      };
      if (images.length) {
        const body = new FormData();
        body.set("payload", JSON.stringify(payload));
        for (const image of images) body.append("images", image);
        return $fetch<AiChatResponse>("/api/ai/chat/images", { method: "POST", body, headers: headers() });
      }
      return $fetch<AiChatResponse>("/api/ai/chat", {
        method: "POST",
        body: payload,
        headers: headers(),
      });
    },
    computeNutritionCost(slug: string) {
      return $fetch<RecipeNutritionCostOut>(`/api/ai/recipes/${slug}/compute-nutrition`, {
        method: "POST",
        headers: headers(),
      });
    },
    twistRecipe(slug: string, prompt: string) {
      return $fetch<RecipeTwistOut>(`/api/ai/recipes/${slug}/twist`, {
        method: "POST",
        body: { prompt },
        headers: headers(),
      });
    },
    organizeRecipe(slug: string) {
      return $fetch<RecipeOrganizeOut>(`/api/ai/recipes/${slug}/organize`, {
        method: "POST",
        headers: headers(),
      });
    },
    generateImage(slug: string, style: "editorial" | "moody" | "daylight" = "editorial") {
      return $fetch<{ recipeSlug: string; promptUsed: string; imageUpdated: boolean }>(
        `/api/ai/recipes/${slug}/generate-image`,
        {
          method: "POST",
          body: { style },
          headers: headers(),
        },
      );
    },
    smartFillMealplan() {
      return $fetch<SmartFillOut>("/api/ai/mealplan/smart-fill", {
        method: "POST",
        headers: headers(),
      });
    },
  };
}
