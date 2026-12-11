<template>
  <v-container fluid class="planner-page">
    <RecipeDialogAddToShoppingList
      v-if="shoppingLists"
      v-model="shoppingListDialog"
      :recipes="rangeRecipes"
      :shopping-lists="shoppingLists"
      @list-created="addShoppingList"
    />
    <GroupMealPlanCalendarDialog v-model="calendarDialog" />
    <MealPlanSmartFillDialog
      v-model="smartFillDialog"
      @added="actions.refreshAll()"
    />
    <MealPlanAddDialog
      v-model="addToPlanDialog"
      :date="selection.range.start"
      :actions="actions"
    />

    <MealPlanPantryDialog
      v-if="group?.aiProviderSettings?.jevConfigured"
      v-model="pantryDialog"
      @added="actions.refreshAll()"
    />

    <div class="toolbar d-flex flex-wrap align-center ga-2 mb-3">
      <v-btn variant="outlined" @click="goToday">
        {{ $t("meal-plan.today") }}
      </v-btn>
      <div class="d-flex align-center">
        <v-btn
          :icon="$globals.icons.chevronLeft"
          :aria-label="$t('general.previous')"
          variant="text"
          density="comfortable"
          @click="step(-1)"
        />
        <v-btn
          :icon="$globals.icons.chevronRight"
          :aria-label="$t('general.next')"
          variant="text"
          density="comfortable"
          @click="step(1)"
        />
      </div>
      <!-- on smaller screens the title opens the calendar in place; large screens always show it beside the plan -->
      <v-btn
        v-if="!sidebar"
        class="title-button px-2"
        variant="text"
        :class="{ 'title-button--open': calendarOpen }"
        :append-icon="$globals.icons.chevronDown"
        :aria-expanded="calendarOpen"
        @click="calendarOpen = !calendarOpen"
      >
        <span class="text-h6">{{ title }}</span>
      </v-btn>
      <span v-else class="text-h6 px-1">{{ title }}</span>

      <v-spacer />

      <v-btn-toggle
        :model-value="selection.view === 'days' ? undefined : selection.view"
        divided
        variant="outlined"
        color="primary"
        density="comfortable"
        @update:model-value="setView"
      >
        <v-btn value="day">
          {{ $t("meal-plan.day-view") }}
        </v-btn>
        <v-btn value="week">
          {{ $t("meal-plan.week-view") }}
        </v-btn>
        <v-btn value="month">
          {{ $t("meal-plan.month-view") }}
        </v-btn>
      </v-btn-toggle>
      <v-btn
        size="small"
        variant="flat"
        color="primary"
        :prepend-icon="$miseIcons.calendarPlus"
        @click="addToPlanDialog = true"
      >
        Add to Plan
      </v-btn>
      <v-btn
        size="small"
        variant="tonal"
        color="primary"
        :prepend-icon="$miseIcons.sparkles"
        @click="smartFillDialog = true"
      >
        Smart Fill
      </v-btn>
      <v-btn
        v-if="group?.aiProviderSettings?.jevConfigured"
        size="small"
        variant="tonal"
        color="primary"
        @click="pantryDialog = true"
      >
        {{ $t("jev.pantry-plan") }}
      </v-btn>
      <v-btn
        size="small"
        variant="outlined"
        :prepend-icon="$globals.icons.freezer"
        @click="freezerDialog = true"
      >
        {{ $t("freezer.planner-title") }}
      </v-btn>
      <v-btn
        size="small"
        variant="outlined"
        :prepend-icon="$miseIcons.graphOutline"
        to="/shopping-lists"
      >
        Flow Map
      </v-btn>
      <v-btn
        :icon="$globals.icons.cartCheck"
        :aria-label="$t('meal-plan.add-all-to-list')"
        :title="$t('meal-plan.add-all-to-list')"
        :disabled="!rangeRecipes.length"
        variant="text"
        @click="addAllToList"
      />
      <v-menu location="bottom end">
        <template #activator="{ props: menuProps }">
          <v-btn v-bind="menuProps" :icon="$globals.icons.dotsVertical" :aria-label="$t('meal-plan.more-planner-actions')" variant="text" />
        </template>
        <v-list density="compact">
          <v-list-item :prepend-icon="$globals.icons.calendar" @click="calendarDialog = true">
            <v-list-item-title>{{ $t("meal-plan.calendar-feed") }}</v-list-item-title>
          </v-list-item>
          <v-list-item :prepend-icon="$globals.icons.cog" to="/household/mealplan/settings">
            <v-list-item-title>{{ $t("meal-plan.meal-plan-rules") }}</v-list-item-title>
          </v-list-item>
        </v-list>
      </v-menu>
    </div>

    <MealPlanFreezer
      v-model="freezerDialog"
      :meals="mealplans ?? []"
      :range="selection.range"
    />

    <v-expand-transition>
      <v-card v-if="!sidebar && calendarOpen" variant="flat" border class="mb-3 d-flex justify-center">
        <MealPlanRangeCalendar
          :selection="selection"
          :first-day-of-week="firstDayOfWeek"
          :version="version"
          @select="select"
        />
      </v-card>
    </v-expand-transition>

    <div class="planner-body">
      <aside v-if="sidebar" class="sidebar">
        <v-card variant="flat" border>
          <MealPlanRangeCalendar
            :selection="selection"
            :first-day-of-week="firstDayOfWeek"
            :version="version"
            @select="select"
          />
        </v-card>
        <MealPlanUnassignedQueue />
      </aside>
      <div class="planner-main">
        <NuxtPage
          :selection="selection"
          :first-day-of-week="firstDayOfWeek"
          :mealplans="mealplans"
          :actions="actions"
          :open-day="openDay"
        />
      </div>
    </div>
  </v-container>
</template>

<script setup lang="ts">
import { format, isValid, parseISO, startOfToday } from "date-fns";
import { useDisplay } from "vuetify";
import GroupMealPlanCalendarDialog from "~/components/Domain/Household/GroupMealPlanCalendarDialog.vue";
import MealPlanRangeCalendar from "~/components/Domain/Mealplan/MealPlanRangeCalendar.vue";
import RecipeDialogAddToShoppingList from "~/components/Domain/Recipe/RecipeDialogAddToShoppingList.vue";
import { useAddToShoppingListDialog } from "~/composables/shopping-list-page/use-add-to-shopping-list-dialog";
import { getScaledRecipes, useMealplans } from "~/composables/use-group-mealplan";
import { useHouseholdSelf } from "~/composables/use-households";
import type { PlannerSelection, PlannerView } from "~/composables/use-mealplan-range-calendar";
import { getLoadRange, isInRange, selectionFor, stepSelection, viewAt } from "~/composables/use-mealplan-range-calendar";
import type { MealPlanCalendarView } from "~/composables/use-users/preferences";
import MealPlanAddDialog from "~/components/Domain/Mealplan/MealPlanAddDialog.vue";
import MealPlanFreezer from "~/components/Domain/Mealplan/MealPlanFreezer.vue";
import MealPlanPantryDialog from "~/components/Domain/Mealplan/MealPlanPantryDialog.vue";
import MealPlanSmartFillDialog from "~/components/Domain/Mealplan/MealPlanSmartFillDialog.vue";
import MealPlanUnassignedQueue from "~/components/Domain/Mealplan/MealPlanUnassignedQueue.vue";
import { useUserMealPlanPreferences } from "~/composables/use-users/preferences";

definePageMeta({
  middleware: ["auth"],
});

const route = useRoute();
const router = useRouter();
const i18n = useI18n();
const display = useDisplay();
const { household, actions: householdActions } = useHouseholdSelf();
const { shoppingLists, open: shoppingListDialog, addAllToList, addShoppingList } = useAddToShoppingListDialog();
const calendarDialog = ref(false);
const addToPlanDialog = ref(false);
const smartFillDialog = ref(false);
const pantryDialog = ref(false);
const freezerDialog = ref(false);
const { group } = useGroupSelf();
const calendarOpen = ref(false);
const sidebar = computed(() => display.lgAndUp.value);

useSeoMeta({
  title: i18n.t("meal-plan.dinner-this-week"),
});

// useHouseholdSelf() caches data in a module-level singleton for the lifetime of the tab,
// so revisiting this page via client-side navigation can otherwise use a stale
// firstDayOfWeek value if household preferences were changed elsewhere (e.g. Admin
// Households panel) in the same session. Force a revalidation whenever this page is entered.
onMounted(() => {
  householdActions.refresh();
});

const firstDayOfWeek = computed(() => household.value?.preferences?.firstDayOfWeek || 0);
const preferences = useUserMealPlanPreferences();

// /planner opens the view page
if (route.path.replace(/\/$/, "") === "/household/mealplan/planner") {
  router.replace({ path: "/household/mealplan/planner/view", query: route.query });
}

function parseDate(value: unknown): Date | undefined {
  if (typeof value !== "string") return undefined;
  const parsed = parseISO(value);
  return isValid(parsed) ? parsed : undefined;
}

const CALENDAR_VIEWS: MealPlanCalendarView[] = ["day", "week", "month"];

/**
 * The view in the URL: `view` and `date` for a day, week or month, or `start` and `end` for any range
 * (which also keeps older links to the planner working). Without either, the last view used, on today.
 */
function selectionFromQuery(): PlannerSelection {
  const view = route.query.view as PlannerView | undefined;
  const date = parseDate(route.query.date);
  const start = parseDate(route.query.start);
  const end = parseDate(route.query.end);

  if (view && CALENDAR_VIEWS.includes(view as MealPlanCalendarView)) {
    return viewAt(view as MealPlanCalendarView, date ?? new Date(), firstDayOfWeek.value);
  }
  if (start && end) {
    return selectionFor(start <= end ? { start, end } : { start: end, end: start }, firstDayOfWeek.value);
  }
  return viewAt(preferences.value.view, new Date(), firstDayOfWeek.value);
}

const selection = ref<PlannerSelection>(selectionFromQuery());

// The household's first day of the week loads after the page; a week view moves to match it
watch(firstDayOfWeek, () => {
  if (selection.value.view === "week") {
    selection.value = viewAt("week", selection.value.range.start, firstDayOfWeek.value);
  }
});

watch(selection, (current) => {
  if (current.view !== "days") {
    preferences.value.view = current.view;
  }
  const query = current.view === "days"
    ? { start: format(current.range.start, "yyyy-MM-dd"), end: format(current.range.end, "yyyy-MM-dd") }
    : { view: current.view, date: format(current.range.start, "yyyy-MM-dd") };
  const targetPath = route.path.replace(/\/$/, "") === "/household/mealplan/planner"
    ? "/household/mealplan/planner/view"
    : route.path;
  router.replace({ path: targetPath, query });
}, { immediate: true });

function select(next: PlannerSelection) {
  selection.value = next;
  calendarOpen.value = false;
}

function step(direction: number) {
  selection.value = stepSelection(selection.value, direction, firstDayOfWeek.value);
}

/** The current view moved to today; a range of days keeps its length and starts today. */
function goToday() {
  const current = selection.value;
  if (current.view === "days") {
    const length = current.range.end.getTime() - current.range.start.getTime();
    const start = startOfToday();
    selection.value = { view: "days", range: { start, end: new Date(start.getTime() + length) } };
    return;
  }
  selection.value = viewAt(current.view, new Date(), firstDayOfWeek.value);
}

function setView(view: MealPlanCalendarView | undefined) {
  if (!view) return;
  // Stay near what is on screen: today if it is shown, otherwise the first day shown
  const anchor = isInRange(new Date(), selection.value.range) ? new Date() : selection.value.range.start;
  selection.value = viewAt(view, anchor, firstDayOfWeek.value);
}

function openDay(date: Date) {
  selection.value = viewAt("day", date, firstDayOfWeek.value);
}

const title = computed(() => {
  const { view, range } = selection.value;
  const locale = i18n.locale.value;
  if (view === "month") {
    return new Intl.DateTimeFormat(locale, { month: "long", year: "numeric" }).format(range.start);
  }
  if (view === "day") {
    return new Intl.DateTimeFormat(locale, { weekday: "short", month: "long", day: "numeric", year: "numeric" }).format(range.start);
  }
  return new Intl.DateTimeFormat(locale, { month: "short", day: "numeric", year: "numeric" }).formatRange(range.start, range.end);
});

const loadRange = computed(() => getLoadRange(selection.value, firstDayOfWeek.value));
const { mealplans, actions } = useMealplans(loadRange);

// The calendar beside the plan loads its own meal dots; this tells it when the meals change
const version = ref(0);
watch(mealplans, () => version.value++);

/** The recipes of the selected days and their weeks, without the extra days around a month */
const rangeRecipes = computed(() => getScaledRecipes((mealplans.value ?? []).filter((meal) => {
  const date = parseISO(meal.date);
  return meal.endDate || isInRange(date, selection.value.range);
})));
</script>

<style scoped>
.planner-page {
  max-width: 1800px;
}

.planner-body {
  display: flex;
  align-items: flex-start;
  gap: 1rem;
}

.sidebar {
  position: sticky;
  top: 72px;
  flex-shrink: 0;
  width: 320px;
}

.planner-main {
  flex-grow: 1;
  min-width: 0;
}

.title-button {
  text-transform: none;
  letter-spacing: normal;
}

.title-button :deep(.v-btn__append) {
  transition: transform 0.2s;
}

.title-button--open :deep(.v-btn__append) {
  transform: rotate(180deg);
}
</style>
