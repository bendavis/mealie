/* tslint:disable */
/* eslint-disable */
/**
/* This file was automatically generated from pydantic models by running pydantic2ts.
/* Do not modify it by hand - just update the pydantic models and then re-run the script
*/

export type AiChatToolStatus = "pending" | "in_progress" | "completed" | "failed";
export type AskAiProvider = "api" | "claude" | "codex" | "agy";

export interface AiChatMessage {
  role: "user" | "assistant";
  text: string;
  toolCalls: AiChatToolCall[];
  attachments: string[];
}
export interface AiChatToolCall {
  id: string;
  title: string | null;
  status: AiChatToolStatus;
}
export interface AiChatPermission {
  id: string;
  kind: "mcp" | "web_search";
  title: string;
}
export interface AiChatPermissionUpdate {
  allow: boolean;
}
export interface AiChatRequest {
  message: string;
  context?: AiScreenContext;
}
export interface AiScreenContext {
  view?: string;
  recipeSlug?: string | null;
  recipeServings?: number | null;
  shoppingListId?: string | null;
  shoppingListName?: string | null;
  mentionedTags?: string[];
}
export interface AiChatResponse {
  reply: string;
  toolsUsed: AiToolExecution[];
  toolCalls: AiChatToolCall[];
  mutated: boolean;
  navigateTo: string | null;
}
export interface AiToolExecution {
  tool: string;
  summary: string;
}
export interface AiChatState {
  provider: AskAiProvider;
  messages: AiChatMessage[];
  busy: boolean;
  permission: AiChatPermission | null;
  activeToolCalls: AiChatToolCall[];
  supportsImages: boolean;
}
export interface IngredientNutritionCostItem {
  ingredient: string;
  calories: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
  estimatedCostUsd: number;
}
export interface JevDuplicateRecipe {
  name: string;
  slug: string;
}
export interface JevOrganizersOut {
  categories: CategoryOut[];
  tags: TagOut[];
}
export interface CategoryOut {
  id: string;
  groupId: string;
  name: string;
  slug: string;
  recipeCount: number;
}
export interface TagOut {
  id: string;
  groupId: string;
  name: string;
  slug: string;
  recipeCount: number;
}
export interface JevPantryPlanOut {
  openDates: string[];
  pantryAvailable: boolean;
  suggestions: JevPantrySuggestion[];
}
export interface JevPantrySuggestion {
  name: string;
  slug: string;
  probability: number;
  recipeId: string;
  date: string;
  pantryFoods: string[];
  lowStockFoods: string[];
}
export interface JevPantryPlanRequest {
  startDate: string;
  prompt?: string;
  maxMinutes?: number | null;
}
export interface JevRecipeDraft {
  name: string;
  ingredients: string[];
}
export interface JevRecipeMatch {
  name: string;
  slug: string;
  probability: number;
}
export interface JevSearchRequest {
  prompt: string;
}
export interface JevSettingsUpdate {
  apiKey: string | null;
}
export interface McpSettingRequest {
  enabled?: boolean | null;
  ask_ai_provider?: AskAiProvider | null;
  acp_owner_only?: boolean | null;
}
export interface McpSettingResponse {
  enabled: boolean;
  url: string | null;
  configuration_error: string | null;
  ask_ai_provider: AskAiProvider;
  acp_owner_only: boolean;
  acp_scope_configured: boolean;
  acp_status: "disabled" | "starting" | "running" | "restarting" | "unavailable";
  acp_configuration_error: string | null;
}
export interface OpenFoodFactsSettingsOut {
  configured: boolean;
}
export interface OpenFoodFactsSettingsUpdate {
  credential: string;
  credentialType?: "password" | "access_token";
}
export interface OrganizeFixItem {
  original: string;
  normalizedQuantity: number | null;
  normalizedUnit: string | null;
  normalizedFood: string;
  reason: string;
}
export interface RecipeGenerateImageOut {
  recipeSlug: string;
  promptUsed: string;
  imageUpdated: boolean;
}
export interface RecipeGenerateImageRequest {
  style?: "editorial" | "moody" | "daylight";
}
export interface RecipeNutritionCostOut {
  servings: number;
  caloriesPerServing: number;
  proteinG: number;
  carbsG: number;
  fatG: number;
  estimatedCostPerServingUsd: number;
  estimatedTotalCostUsd: number;
  breakdown: IngredientNutritionCostItem[];
}
export interface RecipeOrganizeOut {
  fixes: OrganizeFixItem[];
  stepLinks: StepIngredientLinkPreview[];
  applied: boolean;
}
export interface StepIngredientLinkPreview {
  stepIndex: number;
  ingredientIndices: number[];
  detectedDurationSeconds: number | null;
}
export interface RecipeTwistOut {
  suggestedTitle: string;
  addedIngredients: string[];
  addedSteps: string[];
  notes: string;
}
export interface RecipeTwistRequest {
  prompt: string;
}
export interface SmartFillOut {
  detectedLeftovers: string[];
  suggestions: SmartFillSuggestion[];
}
export interface SmartFillSuggestion {
  targetDate: string;
  recipeId: string;
  recipeSlug: string;
  recipeName: string;
  reusedIngredients: string[];
  matchScore: number;
  estimatedSavingsUsd: number;
}
export interface MealieOutModel {}
