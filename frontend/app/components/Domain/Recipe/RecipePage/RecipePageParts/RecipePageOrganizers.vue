<template>
  <div>
    <v-btn
      v-if="isEditForm && isOwnGroup && group?.aiProviderSettings?.jevConfigured"
      class="mb-4"
      color="primary"
      variant="tonal"
      :loading="suggesting"
      @click="assignOrganizers"
    >
      {{ $t("jev.assign-organizers") }}
    </v-btn>
    <!-- Recipe Categories -->
    <v-card
      v-if="recipe.recipeCategory.length > 0 || isEditForm"
      :class="{ 'mt-10': !isEditForm }"
    >
      <v-card-title class="py-2">
        {{ $t("recipe.categories") }}
      </v-card-title>
      <v-divider class="mx-2" />
      <v-card-text>
        <RecipeOrganizerSelector
          v-if="isEditForm"
          v-model="recipe.recipeCategory"
          :return-object="true"
          :show-add="true"
          selector-type="categories"
        />
        <RecipeChips
          v-else
          :items="recipe.recipeCategory"
          v-bind="$attrs"
        />
      </v-card-text>
    </v-card>

    <!-- Recipe Tags -->
    <v-card
      v-if="recipe.tags.length > 0 || isEditForm"
      class="mt-4"
    >
      <v-card-title class="py-2">
        {{ $t("tag.tags") }}
      </v-card-title>
      <v-divider class="mx-2" />
      <v-card-text>
        <RecipeOrganizerSelector
          v-if="isEditForm"
          v-model="recipe.tags"
          :return-object="true"
          :show-add="true"
          selector-type="tags"
        />
        <RecipeChips
          v-else
          :items="recipe.tags"
          url-prefix="tags"
          v-bind="$attrs"
        />
      </v-card-text>
    </v-card>

    <!-- Recipe Tools Edit -->
    <v-card
      v-if="isEditForm"
      class="mt-4"
    >
      <v-card-title class="py-2">
        {{ $t('tool.required-tools') }}
      </v-card-title>
      <v-divider class="mx-2" />
      <v-card-text>
        <RecipeOrganizerSelector
          v-model="recipe.tools"
          selector-type="tools"
        />
      </v-card-text>
    </v-card>

    <RecipeNutrition
      v-if="showNutritionSection"
      v-model="recipe.nutrition"
      class="mt-4"
      :edit="isEditForm"
    />
    <RecipeAssets
      v-if="recipe.settings.showAssets"
      v-model="recipe.assets"
      :edit="isEditForm"
      :slug="recipe.slug"
      :recipe-id="recipe.id"
      :hero-image-url="heroImageUrl"
      :hero-image-alt="recipe.name"
    />
  </div>
</template>

<script setup lang="ts">
import { alert } from "~/composables/use-toast";
import { useJevApi } from "~/lib/api/user/jev";
import { usePageState } from "~/composables/recipe-page/shared-state";
import { useStaticRoutes } from "~/composables/api";
import type { RecipeOut } from "~/lib/api/types/recipe";
import RecipeOrganizerSelector from "@/components/Domain/Recipe/RecipeOrganizerSelector.vue";
import RecipeNutrition from "~/components/Domain/Recipe/RecipeNutrition.vue";
import RecipeChips from "@/components/Domain/Recipe/RecipeChips.vue";
import RecipeAssets from "@/components/Domain/Recipe/RecipeAssets.vue";

const recipe = defineModel<RecipeOut>({ required: true });
const { isEditForm, imageKey } = usePageState(recipe.value.slug);
const { recipeImage } = useStaticRoutes();
const { isOwnGroup } = useLoggedInState();
const { group } = useGroupSelf();
const api = useJevApi();
const i18n = useI18n();
const suggesting = ref(false);

async function assignOrganizers() {
  if (suggesting.value) return;
  const { id, slug, name, recipeIngredient } = recipe.value;
  const ingredients = recipeIngredient.map((item) => {
    const name = [item.food?.name, item.note].filter(Boolean).join(", ");
    return name
      ? [item.quantity, item.unit?.name, name].filter(Boolean).join(" ")
      : item.originalText || item.display;
  }).filter((item): item is string => !!item);
  suggesting.value = true;
  try {
    const suggested = await api.suggestOrganizers(slug, { name, ingredients });
    if (!isEditForm.value || recipe.value.id !== id) return;

    const categories = suggested.categories.filter(
      item => !recipe.value.recipeCategory.some(existing => existing.id === item.id || existing.slug === item.slug),
    );
    const tags = suggested.tags.filter(
      item => !recipe.value.tags.some(existing => existing.id === item.id || existing.slug === item.slug),
    );
    recipe.value.recipeCategory.push(...categories);
    recipe.value.tags.push(...tags);
    alert.info(i18n.t(categories.length || tags.length ? "jev.organizers-added" : "jev.no-organizers-added"));
  }
  catch {
    alert.error(i18n.t("jev.organizers-error"));
  }
  finally {
    suggesting.value = false;
  }
}

const heroImageUrl = computed(() => recipe.value.image ? recipeImage(recipe.value.id, recipe.value.image, imageKey.value) : undefined);

const hasNutritionData = computed(() => {
  const n = recipe.value.nutrition;
  if (!n) return false;
  return Object.values(n).some(v => v !== null && v !== undefined && String(v).trim() !== "");
});

const showNutritionSection = computed(() => isEditForm.value || recipe.value.settings?.showNutrition || hasNutritionData.value);
</script>
