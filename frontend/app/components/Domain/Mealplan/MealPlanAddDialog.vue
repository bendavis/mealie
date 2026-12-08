<template>
  <v-dialog
    v-model="dialog"
    max-width="720px"
    content-class="top-dialog"
    :fullscreen="$vuetify.display.xs"
    :scrollable="false"
  >
    <v-card :rounded="!$vuetify.display.xs" :loading="search.loading.value">
      <v-toolbar color="primary-lighten-1" density="comfortable">
        <v-text-field
          ref="field"
          v-model="search.query.value"
          variant="solo"
          flat
          autocomplete="off"
          bg-color="primary-lighten-1"
          density="compact"
          class="mx-2"
          hide-details
          single-line
          :placeholder="$t('meal-plan.search-recipes-to-add')"
          :prepend-inner-icon="$globals.icons.search"
          @keydown.down.prevent="move(1)"
          @keydown.up.prevent="move(-1)"
          @keydown.enter.prevent="addHighlighted"
        />
        <v-btn :icon="$globals.icons.close" :aria-label="$t('general.close')" variant="text" @click="dialog = false" />
      </v-toolbar>

      <div class="px-4 pt-3">
        <div class="d-flex align-center justify-space-between flex-wrap ga-2 mb-1">
          <div class="text-subtitle-2">
            {{ target }}
          </div>
          <input
            v-if="!endDate"
            v-model="selectedDateIso"
            type="date"
            class="meal-date-input"
            aria-label="Select date for meal plan"
          >
        </div>
        <v-chip-group v-model="entryType" mandatory selected-class="text-primary" class="py-1">
          <v-chip
            v-for="option in planTypeOptions"
            :key="option.value"
            :value="option.value"
            size="small"
            variant="outlined"
            filter
          >
            {{ option.text }}
          </v-chip>
        </v-chip-group>
      </div>
      <v-divider />

      <v-list class="results py-0" lines="two">
        <v-list-item
          v-for="(recipe, index) in search.data.value"
          :key="recipe.id!"
          :active="index === highlighted"
          :disabled="adding.has(recipe.id!)"
          @click="add(recipe)"
        >
          <template #prepend>
            <v-avatar rounded="lg" size="48" class="me-1" :color="recipe.image ? undefined : 'primary'">
              <v-img v-if="recipe.image" :src="recipeSmallImage(recipe.id!, recipe.image)" cover />
              <span v-else class="text-h6">{{ recipe.name?.charAt(0).toUpperCase() }}</span>
            </v-avatar>
          </template>
          <v-list-item-title>{{ recipe.name }}</v-list-item-title>
          <v-list-item-subtitle>{{ recipe.description }}</v-list-item-subtitle>
          <template #append>
            <v-chip v-if="added.get(recipe.id!)" size="small" color="success" variant="tonal" :prepend-icon="$globals.icons.check">
              {{ added.get(recipe.id!) }}
            </v-chip>
            <v-icon v-else :icon="$globals.icons.createAlt" color="primary" />
          </template>
        </v-list-item>
        <v-list-item v-if="!search.loading.value && !search.data.value.length" class="text-medium-emphasis">
          {{ $t("search.no-results") }}
        </v-list-item>
      </v-list>

      <v-divider />
      <v-card-actions>
        <v-btn :prepend-icon="$globals.icons.noteTextOutline" @click="addNote">
          {{ $t("meal-plan.add-a-note") }}
        </v-btn>
        <v-spacer />
        <v-btn color="primary" variant="flat" @click="dialog = false">
          {{ $t("general.done") }}
        </v-btn>
      </v-card-actions>
    </v-card>
  </v-dialog>
</template>

<script setup lang="ts">
import { format } from "date-fns";
import { useUserApi } from "~/composables/api";
import { useStaticRoutes } from "~/composables/api/static-routes";
import { useRecipeSearch } from "~/composables/recipes/use-recipe-search";
import { usePlanTypeOptions } from "~/composables/use-group-mealplan";
import type { useMealplans } from "~/composables/use-group-mealplan";
import { alert } from "~/composables/use-toast";
import type { PlanEntryType } from "~/lib/api/types/meal-plan";
import type { RecipeSummary } from "~/lib/api/types/recipe";

const props = defineProps<{
  date: Date | null;
  /** Set to add meals for the whole week */
  endDate?: Date | null;
  actions: ReturnType<typeof useMealplans>["actions"];
}>();

const emit = defineEmits<{
  /** "Add a note" was picked: the planner opens the note form for the same day */
  note: [entryType: PlanEntryType];
}>();

const dialog = defineModel<boolean>({ default: false });

const api = useUserApi();
const i18n = useI18n();
const planTypeOptions = usePlanTypeOptions();
const { recipeSmallImage } = useStaticRoutes();
const search = useRecipeSearch(api);

// The meal type stays as picked for the next day added, within one visit to the planner
const entryType = ref<PlanEntryType>("dinner");
const selectedDateIso = ref(props.date ? format(props.date, "yyyy-MM-dd") : format(new Date(), "yyyy-MM-dd"));
const highlighted = ref(-1);
const field = ref<{ focus: () => void } | null>(null);
/** Recipes added while the dialog is open, with the meal type they were added as */
const added = reactive(new Map<string, string>());
const adding = reactive(new Set<string>());

const target = computed(() => {
  if (props.endDate && props.date) {
    return `${i18n.t("meal-plan.whole-week")} · ${i18n.d(props.date, "short")} - ${i18n.d(props.endDate, "short")}`;
  }
  const activeDate = selectedDateIso.value ? new Date(`${selectedDateIso.value}T12:00:00`) : props.date;
  if (!activeDate || Number.isNaN(activeDate.getTime())) return "";
  return new Intl.DateTimeFormat(i18n.locale.value, { weekday: "long", month: "long", day: "numeric" }).format(activeDate);
});

watch(dialog, async (open) => {
  if (open) {
    selectedDateIso.value = props.date ? format(props.date, "yyyy-MM-dd") : format(new Date(), "yyyy-MM-dd");
    added.clear();
    highlighted.value = -1;
    search.query.value = "";
    // An empty search lists recipes by name, so there is something to pick before typing
    await search.trigger();
    await nextTick();
    field.value?.focus();
  }
});

// After a meal type is picked, typing and Enter go to the search again
watch(entryType, () => field.value?.focus());

watch(() => search.data.value, () => {
  highlighted.value = search.data.value.length ? 0 : -1;
});

function move(step: number) {
  const count = search.data.value.length;
  if (!count) return;
  highlighted.value = (highlighted.value + step + count) % count;
}

function addHighlighted() {
  const recipe = search.data.value[Math.max(highlighted.value, 0)];
  if (recipe) add(recipe);
}

async function add(recipe: RecipeSummary) {
  const dateStr = props.endDate && props.date ? format(props.date, "yyyy-MM-dd") : selectedDateIso.value;
  if (!dateStr || !recipe.id || adding.has(recipe.id)) return;
  adding.add(recipe.id);
  try {
    const { data } = await api.mealplans.createOne({
      date: dateStr,
      endDate: props.endDate ? format(props.endDate, "yyyy-MM-dd") : null,
      entryType: entryType.value,
      title: "",
      text: "",
      recipeId: recipe.id,
    });
    if (data) {
      added.set(recipe.id, planTypeOptions.find(option => option.value === entryType.value)?.text ?? "");
      props.actions.refreshAll();
    }
    else {
      alert.error(i18n.t("recipe.failed-to-add-recipe-to-mealplan"));
    }
  }
  finally {
    adding.delete(recipe.id);
  }
}

function addNote() {
  dialog.value = false;
  emit("note", entryType.value);
}
</script>

<style scoped>
.meal-date-input {
  padding: 4px 8px;
  border-radius: 6px;
  border: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
  background: transparent;
  color: inherit;
  font-size: 0.85rem;
}

.results {
  max-height: min(60vh, 560px);
  overflow-y: auto;
}

@media (max-width: 599.98px) {
  .meal-date-input {
    padding: 4px 8px;
    border-radius: 6px;
    border: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
    background: transparent;
    color: inherit;
    font-size: 0.85rem;
  }

  .results {
    max-height: none;
    flex-grow: 1;
  }
}
</style>
