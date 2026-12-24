import type { JevOrganizersOut, JevPantryPlanOut, JevPantryPlanRequest, JevRecipeDraft, JevRecipeMatch } from "~/lib/api/types/ai";

export function useJevApi() {
  const auth = useMealieAuth();
  const prefix = "/api/ai/jev";

  function headers() {
    return auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  }

  return {
    setKey(apiKey: string | null) {
      return $fetch(`${prefix}/settings`, { method: "PUT", headers: headers(), body: { apiKey } });
    },
    testKey() {
      return $fetch(`${prefix}/settings/test`, { method: "POST", headers: headers() });
    },
    search(prompt: string) {
      return $fetch<JevRecipeMatch[]>(`${prefix}/search`, { method: "POST", headers: headers(), body: { prompt } });
    },
    pantryPlan(body: JevPantryPlanRequest) {
      return $fetch<JevPantryPlanOut>(`${prefix}/pantry-plan`, { method: "POST", headers: headers(), body });
    },
    suggestOrganizers(slug: string, draft: JevRecipeDraft) {
      return $fetch<JevOrganizersOut>(`${prefix}/recipes/${encodeURIComponent(slug)}/organizers`, {
        method: "POST",
        headers: headers(),
        body: draft,
      });
    },
  };
}
