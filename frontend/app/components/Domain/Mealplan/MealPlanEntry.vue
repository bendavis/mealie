<template>
  <!-- the full card brings its own link and menu; the smaller sizes open the details below -->
  <div v-if="density === 'card'" class="meal-card" :class="{ 'meal--past': past }">
    <RecipeCardMobile
      :recipe-id="meal.recipe?.id ?? ''"
      :scale="meal.recipeScale ?? 1"
      :rating="meal.recipe?.rating ?? 0"
      :slug="meal.recipe?.slug ?? meal.title ?? ''"
      :description="meal.recipe?.description ?? meal.text ?? ''"
      :name="name"
      :image="meal.recipe?.image ?? undefined"
      :tags="meal.recipe?.tags ?? []"
      :context-menu-leading-items="cardMenuItems"
      @mealplan-remove="remove"
      @mealplan-edit="calendar.editMeal(meal)"
    >
      <template v-if="!meal.recipe" #context-menu>
        <v-btn
          :icon="$globals.icons.dotsHorizontal"
          :aria-label="$t('meal-plan.edit-meal-plan')"
          variant="text"
          class="ml-auto"
          @click="calendar.editMeal(meal)"
        />
      </template>
    </RecipeCardMobile>
    <div class="d-flex flex-wrap align-center ga-2 pt-1">
      <v-btn
        v-if="calendar.coarsePointer.value"
        class="meal-drag-handle"
        :icon="$globals.icons.arrowUpDown"
        :aria-label="$t('meal-plan.move-meal')"
        size="small"
        variant="text"
      />
      <v-btn
        v-if="meal.endDate"
        color="primary"
        density="comfortable"
        :prepend-icon="$globals.icons.potSteam"
        @click="cookToday"
      >
        {{ $t("meal-plan.cooking-it-today") }}
      </v-btn>
      <v-btn
        v-if="meal.recipe"
        :color="isCooked ? 'success' : undefined"
        :variant="isCooked ? 'tonal' : 'outlined'"
        size="small"
        :prepend-icon="isCooked ? $miseIcons.checkCircle : $miseIcons.checkCircleOutline"
        :loading="markingCooked"
        @click="toggleCooked"
      >
        {{ isCooked ? "Cooked" : "Mark Cooked" }}
      </v-btn>
      <v-btn
        v-if="meal.recipe && meal.entryType"
        class="ms-auto"
        :icon="$globals.icons.diceMultiple"
        :aria-label="$t('meal-plan.randomize-recipe')"
        :title="$t('meal-plan.randomize-recipe')"
        size="small"
        variant="text"
        @click="randomize"
      />
      <MealPlanScaleControl v-if="meal.recipe" class="flex-shrink-0" :class="{ 'ms-auto': !meal.entryType }" :meal="meal" :actions="calendar.actions" />
    </div>
  </div>

  <v-menu
    v-else
    v-model="open"
    :close-on-content-click="false"
    location="bottom"
    max-width="340"
  >
    <template #activator="{ props: menuProps }">
      <button
        type="button"
        class="meal"
        :class="[`meal--${density}`, { 'meal--past': past }]"
        :title="name"
        v-bind="menuProps"
      >
        <span class="meal-image" :class="{ 'meal-image--empty': !imageUrl }">
          <img v-if="imageUrl" :src="imageUrl" alt="" loading="lazy" @error="imageFailed = true">
          <v-icon v-else-if="!meal.recipe" :icon="$globals.icons.noteTextOutline" size="small" />
          <span v-else class="meal-initial" aria-hidden="true">{{ initial }}</span>
        </span>
        <span v-if="density === 'thumb'" class="d-sr-only">{{ name }}</span>
        <span v-else class="meal-text">
          <span class="meal-name">{{ name }}</span>
          <span v-if="density === 'tile' && meal.entryType" class="meal-type">{{ entryTypeText }}</span>
        </span>
      </button>
    </template>

    <v-card :class="{ 'meal--past': past }">
      <v-img v-if="imageUrl" :src="largeImageUrl" height="140" cover class="meal-details-image" />
      <v-card-item>
        <v-card-title class="text-wrap">
          {{ name }}
        </v-card-title>
        <v-card-subtitle>{{ dateText }}</v-card-subtitle>
      </v-card-item>
      <v-card-text v-if="!meal.recipe && meal.text" class="pb-0">
        {{ meal.text }}
      </v-card-text>
      <v-card-text class="d-flex flex-wrap align-center ga-2">
        <v-menu v-if="meal.entryType">
          <template #activator="{ props: typeProps }">
            <v-chip
              v-bind="typeProps"
              label
              size="small"
              color="accent"
              variant="elevated"
              :prepend-icon="$globals.icons.tags"
            >
              {{ entryTypeText }}
            </v-chip>
          </template>
          <v-list density="compact">
            <v-list-item
              v-for="option in planTypeOptions"
              :key="option.value"
              :active="option.value === meal.entryType"
              @click="calendar.actions.setType(meal, option.value)"
            >
              <v-list-item-title>{{ option.text }}</v-list-item-title>
            </v-list-item>
          </v-list>
        </v-menu>
        <MealPlanScaleControl v-if="meal.recipe" class="ms-auto" :meal="meal" :actions="calendar.actions" />
      </v-card-text>
      <v-card-actions class="flex-wrap">
        <v-btn v-if="recipeRoute" :to="recipeRoute" color="primary" variant="flat" :prepend-icon="$globals.icons.primary">
          {{ $t("meal-plan.open-recipe") }}
        </v-btn>
        <v-btn v-if="meal.endDate" color="primary" :prepend-icon="$globals.icons.potSteam" @click="cookToday">
          {{ $t("meal-plan.cooking-it-today") }}
        </v-btn>
        <v-btn
          v-if="meal.recipe"
          :color="isCooked ? 'success' : undefined"
          :variant="isCooked ? 'tonal' : 'outlined'"
          size="small"
          :prepend-icon="isCooked ? $miseIcons.checkCircle : $miseIcons.checkCircleOutline"
          :loading="markingCooked"
          @click="toggleCooked"
        >
          {{ isCooked ? "Cooked" : "Cooked?" }}
        </v-btn>
        <v-spacer />
        <v-btn
          :icon="$globals.icons.calendarEdit"
          :aria-label="$t('meal-plan.edit-meal-plan')"
          :title="$t('meal-plan.edit-meal-plan')"
          variant="text"
          @click="open = false; calendar.editMeal(meal)"
        />
        <v-btn
          v-if="meal.recipe && meal.entryType"
          :icon="$globals.icons.diceMultiple"
          :aria-label="$t('meal-plan.randomize-recipe')"
          :title="$t('meal-plan.randomize-recipe')"
          variant="text"
          @click="randomize"
        />
        <v-btn
          :icon="$globals.icons.delete"
          :aria-label="$t('meal-plan.remove-from-plan')"
          :title="$t('meal-plan.remove-from-plan')"
          variant="text"
          color="error"
          @click="remove"
        />
      </v-card-actions>
    </v-card>
  </v-menu>
  <MealPlanCookedCheckInDialog
    v-model="checkInOpen"
    :recipe-name="meal.recipe?.name || name"
    :saving="markingCooked"
    @confirm="confirmCheckIn"
  />
</template>

<script setup lang="ts">
import { format, parseISO } from "date-fns";
import MealPlanScaleControl from "~/components/Domain/Mealplan/MealPlanScaleControl.vue";
import MealPlanCookedCheckInDialog from "~/components/Domain/Mealplan/MealPlanCookedCheckInDialog.vue";
import RecipeCardMobile from "~/components/Domain/Recipe/RecipeCardMobile.vue";
import { useUserApi } from "~/composables/api";
import { useStaticRoutes } from "~/composables/api/static-routes";
import { getEntryTypeText, usePlanTypeOptions } from "~/composables/use-group-mealplan";
import type { MealDensity } from "~/composables/use-mealplan-calendar";
import { useMealPlanCalendar } from "~/composables/use-mealplan-calendar";
import type { PlanEntryOut } from "~/lib/api/types/meal-plan";

const props = defineProps<{
  meal: PlanEntryOut;
  density: MealDensity;
  /** The day of the meal is over */
  past?: boolean;
}>();

const calendar = useMealPlanCalendar();
const api = useUserApi();
const i18n = useI18n();
const auth = useMealieAuth();
const route = useRoute();
const { recipeSmallImage, recipeImage } = useStaticRoutes();
const planTypeOptions = usePlanTypeOptions();
const { $globals } = useNuxtApp();

const open = ref(false);
const imageFailed = ref(false);

const name = computed(() => props.meal.recipe?.name ?? props.meal.title ?? "");
const initial = computed(() => name.value.trim().charAt(0).toUpperCase());
const entryTypeText = computed(() => props.meal.entryType ? getEntryTypeText(props.meal.entryType) : "");

const imageUrl = computed(() => {
  const recipe = props.meal.recipe;
  if (!recipe?.image || imageFailed.value) return "";
  return recipeSmallImage(recipe.id!, recipe.image);
});
const largeImageUrl = computed(() => props.meal.recipe ? recipeImage(props.meal.recipe.id!, props.meal.recipe.image) : "");

const dateText = computed(() => {
  const start = i18n.d(parseISO(props.meal.date), "short");
  return props.meal.endDate ? `${start} - ${i18n.d(parseISO(props.meal.endDate), "short")}` : start;
});

const recipeRoute = computed(() => {
  const recipe = props.meal.recipe;
  if (!recipe?.slug) return "";
  const groupSlug = route.params.groupSlug || auth.user.value?.groupSlug || "";
  const path = `/g/${groupSlug}/r/${recipe.slug}`;
  const scale = props.meal.recipeScale ?? 1;
  return scale === 1 ? path : `${path}?scale=${scale}`;
});

const cardMenuItems = computed(() => [
  {
    title: i18n.t("meal-plan.remove-from-plan"),
    icon: $globals.icons.calendarRemove,
    color: undefined,
    event: "mealplanRemove",
    isPublic: false,
  },
  {
    title: i18n.t("meal-plan.edit-meal-plan"),
    icon: $globals.icons.calendarEdit,
    color: undefined,
    event: "mealplanEdit",
    isPublic: false,
  },
]);

function remove() {
  open.value = false;
  calendar.actions.deleteOne(props.meal.id);
}

const isCooked = ref(Boolean((props.meal as any).cooked));
const markingCooked = ref(false);
const checkInOpen = ref(false);

watch(
  () => (props.meal as any).cooked,
  (val) => {
    isCooked.value = Boolean(val);
  },
);

async function persistCooked(cooked: boolean, rating: number | null = null, note: string | null = null) {
  markingCooked.value = true;
  try {
    await $fetch(`/api/households/mealplans/${props.meal.id}/cooked`, {
      method: "POST",
      body: { cooked, createTimelineEvent: cooked, rating, note },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    isCooked.value = cooked;
  }
  catch {
    // Non-blocking
  }
  finally {
    markingCooked.value = false;
  }
}

function toggleCooked() {
  const next = !isCooked.value;
  if (next && props.meal.recipe && !props.meal.recipe.rating) {
    checkInOpen.value = true;
    return;
  }
  persistCooked(next);
}

async function confirmCheckIn(payload: { rating: number | null; note: string | null }) {
  checkInOpen.value = false;
  await persistCooked(true, payload.rating, payload.note);
}

/** Moves a week entry onto today, so it's treated like any other meal made today */
function cookToday() {
  open.value = false;
  calendar.actions.updateOne({ ...props.meal, date: format(new Date(), "yyyy-MM-dd"), endDate: null });
}

async function randomize() {
  const meal = props.meal;
  if (!meal.entryType) return;
  open.value = false;

  // Create the new random entry first, so a failure here doesn't lose the current entry
  const { data: created } = await api.mealplans.setRandom({
    date: meal.date,
    endDate: meal.endDate,
    entryType: meal.entryType,
  });

  if (created) {
    await api.mealplans.deleteOne(meal.id);
    calendar.actions.refreshAll();
  }
}
</script>

<style scoped>
.meal {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  width: 100%;
  min-width: 0;
  padding: 0.125rem;
  border: 0;
  border-radius: 6px;
  background: none;
  color: inherit;
  font: inherit;
  text-align: start;
  cursor: pointer;
}

.meal:hover,
.meal:focus-visible {
  background-color: rgba(var(--v-theme-on-surface), 0.06);
}

.meal:focus-visible {
  outline: 2px solid rgb(var(--v-theme-primary));
}

.meal-image {
  position: relative;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  background-color: rgba(var(--v-theme-primary), 0.15);
  color: rgb(var(--v-theme-primary));
}

.meal-image img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.meal-initial {
  font-weight: 600;
}

.meal-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.meal-name {
  overflow: hidden;
  text-overflow: ellipsis;
}

.meal-type {
  font-size: 0.75rem;
  color: rgba(var(--v-theme-on-surface), var(--v-medium-emphasis-opacity));
}

/* image only: a small round thumbnail, for month cells on a phone */
.meal--thumb {
  width: auto;
  padding: 1px;
  border-radius: 999px;
}

.meal--thumb .meal-image {
  width: 1.5rem;
  height: 1.5rem;
  border-radius: 999px;
  font-size: 0.75rem;
}

/* one line: a small image and the name, for month cells and the agenda; as wide as its text, so the rest of the day takes clicks */
.meal--line {
  width: auto;
  max-width: 100%;
  font-size: 0.8125rem;
  line-height: 1.25;
}

.meal--line .meal-image {
  width: 1.5rem;
  height: 1.5rem;
  border-radius: 4px;
  font-size: 0.75rem;
}

.meal--line .meal-name {
  white-space: nowrap;
}

/* a tile: the image across the top, then the name on up to two lines, for the week columns */
.meal--tile {
  flex-direction: column;
  align-items: stretch;
  gap: 0.25rem;
  padding: 0.25rem;
}

.meal--tile .meal-image {
  width: 100%;
  aspect-ratio: 3 / 2;
  border-radius: 6px;
}

.meal--tile .meal-name {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  font-size: 0.875rem;
  font-weight: 500;
  line-height: 1.25;
}

/* days that are over: the images turn gray and the text fades */
.meal--past .meal-image img,
.meal--past :deep(.v-img__img),
.meal--past.meal-details-image {
  filter: grayscale(1);
  opacity: 0.6;
}

.meal--past .meal-name,
.meal--past .meal-image--empty {
  opacity: 0.7;
}

.meal-card.meal--past :deep(.v-card) {
  opacity: 0.75;
}
</style>
