<template>
  <RecipeDialogAddToShoppingList
    v-if="shoppingLists"
    v-model="shoppingListDialog"
    :recipes="recipes"
    :shopping-lists="shoppingLists"
    @list-created="addShoppingList"
  />
  <v-menu location="bottom end">
    <template #activator="{ props: menuProps }">
      <v-btn
        v-bind="menuProps"
        :icon="$globals.icons.createAlt"
        :aria-label="label"
        :title="label"
        :size="size"
        variant="text"
        density="comfortable"
        class="day-add"
      />
    </template>
    <v-list density="compact">
      <v-list-item :prepend-icon="$globals.icons.createAlt" @click="calendar.createMeal(day, endDate)">
        <v-list-item-title>{{ $t("general.new") }}</v-list-item-title>
      </v-list-item>
      <v-list-item :prepend-icon="$globals.icons.potSteam" @click="randomMeal('dinner')">
        <v-list-item-title>{{ $t("meal-plan.random-dinner") }}</v-list-item-title>
      </v-list-item>
      <v-list-item :prepend-icon="$globals.icons.bowlMixOutline" @click="randomMeal('side')">
        <v-list-item-title>{{ $t("meal-plan.random-side") }}</v-list-item-title>
      </v-list-item>
      <v-menu location="end" open-on-click>
        <template #activator="{ props: subProps }">
          <v-list-item v-bind="subProps" :prepend-icon="$globals.icons.diceMultiple" :append-icon="$globals.icons.chevronRight">
            <v-list-item-title>{{ $t("meal-plan.random-meal") }}</v-list-item-title>
          </v-list-item>
        </template>
        <v-list density="compact">
          <v-list-item v-for="option in planTypeOptions" :key="option.value" @click="randomMeal(option.value)">
            <v-list-item-title>{{ option.text }}</v-list-item-title>
          </v-list-item>
        </v-list>
      </v-menu>
      <v-divider />
      <v-list-item
        :prepend-icon="$globals.icons.cartCheck"
        :disabled="!recipes.length"
        @click="addAllToList()"
      >
        <v-list-item-title>{{ endDate ? $t("meal-plan.add-week-to-list") : $t("meal-plan.add-day-to-list") }}</v-list-item-title>
      </v-list-item>
    </v-list>
  </v-menu>
</template>

<script setup lang="ts">
import { format } from "date-fns";
import RecipeDialogAddToShoppingList from "~/components/Domain/Recipe/RecipeDialogAddToShoppingList.vue";
import { useUserApi } from "~/composables/api";
import { useAddToShoppingListDialog } from "~/composables/shopping-list-page/use-add-to-shopping-list-dialog";
import { getScaledRecipes, usePlanTypeOptions } from "~/composables/use-group-mealplan";
import { useMealPlanCalendar } from "~/composables/use-mealplan-calendar";
import type { PlanEntryOut, PlanEntryType } from "~/lib/api/types/meal-plan";

const props = withDefaults(defineProps<{
  day: Date;
  /** Set for a week, whose meals aren't planned for a specific day */
  endDate?: Date | null;
  meals: PlanEntryOut[];
  size?: string;
}>(), {
  endDate: null,
  size: "small",
});

const calendar = useMealPlanCalendar();
const api = useUserApi();
const i18n = useI18n();
const planTypeOptions = usePlanTypeOptions();
const { open: shoppingListDialog, shoppingLists, addAllToList, addShoppingList } = useAddToShoppingListDialog();

const recipes = computed(() => getScaledRecipes(props.meals));
const label = computed(() => props.endDate
  ? i18n.t("meal-plan.add-meal-to-week")
  : i18n.t("meal-plan.add-meal-to-day", { day: i18n.d(props.day, "short") }));

async function randomMeal(entryType: PlanEntryType) {
  const { data } = await api.mealplans.setRandom({
    date: format(props.day, "yyyy-MM-dd"),
    endDate: props.endDate ? format(props.endDate, "yyyy-MM-dd") : null,
    entryType,
  });

  if (data) {
    calendar.actions.refreshAll();
  }
}
</script>

<style scoped>
/* every day has one, so they stay quiet; they are still visible without hover */
.day-add {
  opacity: 0.45;
}

.day-add:hover,
.day-add:focus-visible,
.day-add[aria-expanded="true"] {
  opacity: 1;
}
</style>
