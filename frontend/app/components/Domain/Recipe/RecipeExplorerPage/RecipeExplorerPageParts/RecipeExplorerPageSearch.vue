<template>
  <div class="search-container pb-8">
    <form
      class="search-box pa-2"
      @submit.prevent="search"
    >
      <div class="d-flex justify-center mb-2">
        <v-text-field
          ref="input"
          v-model="state.search"
          variant="outlined"
          hide-details
          clearable
          color="primary"
          :placeholder="$t('search.search-placeholder')"
          :prepend-inner-icon="$globals.icons.search"
          @keyup.enter="hideKeyboard"
        >
          <template #append-inner>
            <RecipeSearchTips />
          </template>
        </v-text-field>
      </div>
      <RecipeSearchControls :mode="state.searchMode" :query="state.search" @update:mode="setSearchMode" />
      <div class="search-row">
        <QueryFilterChips
          v-model:fields="filterFields"
          :field-defs="fieldDefs"
        />
        <!-- Sort Options -->
        <v-menu
          location="bottom end"
          :offset="8"
        >
          <template #activator="{ props }">
            <v-btn
              class="ml-auto"
              size="small"
              color="accent"
              :aria-label="$t('search.sort-by', { sort: selectedSort?.name || '' })"
              v-bind="props"
            >
              <v-icon :start="!$vuetify.display.xs">
                {{ selectedSort?.icon || $globals.icons.sortAscending }}
              </v-icon>
              {{ $vuetify.display.xs ? null : selectedSort?.name }}
            </v-btn>
          </template>
          <v-card>
            <v-list>
              <v-list-item
                v-for="v in sortable"
                :key="v.name"
                :active="state.orderBy === v.value && (v.value === 'random' || state.orderDirection === v.direction)"
                slim
                density="comfortable"
                @click.stop="selectSort(v.value, v.direction)"
              >
                <template #prepend>
                  <v-icon>{{ v.icon }}</v-icon>
                </template>
                <template #title>
                  <span>{{ v.name }}</span>
                </template>
              </v-list-item>
            </v-list>
          </v-card>
        </v-menu>

        <v-btn
          size="small"
          color="accent"
          @click="reset"
        >
          <v-icon start>
            {{ $globals.icons.refresh }}
          </v-icon>
          {{ $t("general.reset") }}
        </v-btn>
      </div>
    </form>
  </div>
</template>

<script setup lang="ts">
import {
  mdiSortAlphabeticalAscending,
  mdiSortAlphabeticalDescending,
  mdiSortCalendarAscending,
  mdiSortCalendarDescending,
  mdiSortClockAscending,
  mdiSortClockDescending,
  mdiSortNumericAscending,
  mdiSortNumericDescending,
} from "@mdi/js";
import QueryFilterChips from "~/components/Domain/QueryFilterChips.vue";
import RecipeSearchControls from "~/components/Domain/Recipe/RecipeSearchControls.vue";
import RecipeSearchTips from "~/components/Domain/Recipe/RecipeSearchTips.vue";
import { recipeSortOptions } from "~/composables/use-recipe-search-options";
import { useRecipeExplorerSearch, clearRecipeExplorerSearchState } from "~/composables/use-recipe-explorer-search";

const emit = defineEmits<{
  ready: [];
}>();

const auth = useMealieAuth();
const { isOwnGroup } = useLoggedInState();
const route = useRoute();
const { $globals } = useNuxtApp();
const i18n = useI18n();

const groupSlug = computed(() => route.params.groupSlug as string || auth.user.value?.groupSlug || "");

const {
  state,
  fieldDefs,
  filterFields,
  passedQueryWithSeed,
  search,
  reset,
  selectSort,
  filterItems,
  initialize,
} = useRecipeExplorerSearch(groupSlug);

defineExpose({
  state,
  search,
  passedQueryWithSeed,
  filterItems,
});

onMounted(async () => {
  await initialize();
  emit("ready");
});

onUnmounted(() => {
  // Clear the cache when component unmounts to ensure fresh state on remount
  clearRecipeExplorerSearchState(groupSlug.value);
});

const calendarSortIcons = { asc: mdiSortCalendarAscending, desc: mdiSortCalendarDescending };
const sortIcons = {
  name: { asc: mdiSortAlphabeticalAscending, desc: mdiSortAlphabeticalDescending },
  created_at: calendarSortIcons,
  rating: { asc: mdiSortNumericAscending, desc: mdiSortNumericDescending },
  total_time_seconds: { asc: mdiSortClockAscending, desc: mdiSortClockDescending },
  last_made: calendarSortIcons,
  updated_at: calendarSortIcons,
  random: { asc: $globals.icons.diceMultiple, desc: $globals.icons.diceMultiple },
};
const sortable = computed(() => recipeSortOptions
  .filter(([field]) => isOwnGroup.value || field !== "last_made")
  .map(([value, direction, label]) => ({ value, direction, name: i18n.t(`search.sort-options.${label}`), icon: sortIcons[value][direction] })));
const selectedSort = computed(() => sortable.value.find(option => option.value === state.value.orderBy && (option.value === "random" || option.direction === state.value.orderDirection)));

// Methods
const input: Ref<any> = ref(null);

function hideKeyboard() {
  input.value?.blur();
}

async function setSearchMode(mode: "all" | "any") {
  state.value.searchMode = mode;
  await search();
}
</script>

<style scoped>
.search-row {
  display: flex;
  flex-wrap: wrap;
  gap: 0.65rem;
  margin-top: 1rem;
}

.search-container {
  display: flex;
  justify-content: center;
}

.search-box {
  width: 950px;
}
</style>
