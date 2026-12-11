import { BaseCRUDAPIReadOnly } from "../base/base-clients";
import type { PaginationData } from "../types/non-generated";
import type { QueryValue } from "../base/route";
import type { UserOut } from "~/lib/api/types/user";
import type {
  HouseholdOut,
  HouseholdStatistics,
  HouseholdPreferencesOut,
  SetPermissions,
  HouseholdPreferencesUpdate,
  InviteTokenCreate,
  InviteTokenOut,
  HouseholdSummary,
  HouseholdRecipeSummary,
  FreezerItemCreate,
  FreezerItemOut,
  FreezerMealIngredientOut,
  FreezerScheduleUpdate,
} from "~/lib/api/types/household";
import type { IngredientFoodOut } from "~/lib/api/types/recipe";

const prefix = "/api";

const routes = {
  households: `${prefix}/groups/households`,
  householdsSelf: `${prefix}/households/self`,
  members: `${prefix}/households/members`,
  permissions: `${prefix}/households/permissions`,

  preferences: `${prefix}/households/preferences`,
  statistics: `${prefix}/households/statistics`,
  invitation: `${prefix}/households/invitations`,
  pantryFood: (foodId: string) => `${prefix}/households/pantry/${foodId}`,
  freezer: `${prefix}/households/freezer`,
  freezerItem: (id: string) => `${prefix}/households/freezer/${id}`,

  householdsId: (id: string | number) => `${prefix}/groups/households/${id}`,
  householdsSelfRecipesSlug: (recipeSlug: string) => `${prefix}/households/self/recipes/${recipeSlug}`,
};

export class HouseholdAPI extends BaseCRUDAPIReadOnly<HouseholdSummary> {
  override baseRoute = routes.households;
  override itemRoute = routes.householdsId;
  /** Returns the Household Data for the Current User
   */
  async getCurrentUserHousehold() {
    return await this.requests.get<HouseholdOut>(routes.householdsSelf);
  }

  async getCurrentUserHouseholdRecipe(recipeSlug: string) {
    return await this.requests.get<HouseholdRecipeSummary>(routes.householdsSelfRecipesSlug(recipeSlug));
  }

  async setPreferences(payload: HouseholdPreferencesUpdate) {
    // TODO: This should probably be a patch request, which isn't offered by the API currently
    return await this.requests.put<HouseholdPreferencesOut, HouseholdPreferencesUpdate>(routes.preferences, payload);
  }

  async createInvitation(payload: InviteTokenCreate) {
    return await this.requests.post<InviteTokenOut>(routes.invitation, payload);
  }

  async fetchMembers(page = 1, perPage = -1, params = {} as Record<string, QueryValue>) {
    return await this.requests.get<PaginationData<UserOut>>(routes.members, { page, perPage, ...params });
  }

  async setMemberPermissions(payload: SetPermissions) {
    // TODO: This should probably be a patch request, which isn't offered by the API currently
    return await this.requests.put<UserOut, SetPermissions>(routes.permissions, payload);
  }

  async addFoodToPantry(foodId: string) {
    return await this.requests.put<IngredientFoodOut, object>(routes.pantryFood(foodId), {});
  }

  async removeFoodFromPantry(foodId: string) {
    return await this.requests.delete<IngredientFoodOut>(routes.pantryFood(foodId));
  }

  async getFreezerItems() {
    return await this.requests.get<FreezerItemOut[]>(routes.freezer);
  }

  async addFreezerItem(payload: FreezerItemCreate) {
    return await this.requests.post<FreezerItemOut>(routes.freezer, payload);
  }

  async updateFreezerItem(id: string, payload: FreezerItemCreate) {
    return await this.requests.put<FreezerItemOut, FreezerItemCreate>(routes.freezerItem(id), payload);
  }

  async takeOutFreezerItem(id: string) {
    return await this.requests.delete<FreezerItemOut>(routes.freezerItem(id));
  }

  async scheduleFreezerItem(id: string, payload: FreezerScheduleUpdate) {
    return await this.requests.put<FreezerItemOut, FreezerScheduleUpdate>(`${routes.freezerItem(id)}/schedule`, payload);
  }

  async getFreezerMealOptions(mealId: number) {
    return await this.requests.get<FreezerMealIngredientOut[]>(`${routes.freezer}/meal-options/${mealId}`);
  }

  async statistics() {
    return await this.requests.get<HouseholdStatistics>(routes.statistics);
  }
}
