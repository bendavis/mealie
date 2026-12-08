<template>
  <div style="height: 100%;">
    <v-row class="mb-0 mt-3 mx-7 align-center">
      <v-col cols="auto" class="py-1">
        <span
          v-if="totalEvents > 0"
          class="text-caption text-medium-emphasis"
        >
          Showing {{ timelineEvents.length }} of {{ totalEvents }} events
        </span>
      </v-col>
      <v-spacer />
      <v-col cols="auto" class="text-right py-1 d-flex align-center ga-2">
        <v-btn
          size="small"
          :variant="preferences.types.includes('system') ? 'outlined' : 'tonal'"
          :color="preferences.types.includes('system') ? undefined : 'primary'"
          @click="toggleEventTypeOption('system')"
        >
          {{ preferences.types.includes("system") ? "Hide System Events" : "System Hidden" }}
        </v-btn>
        <!-- Filters -->
        <v-menu
          offset-y
          bottom
          start
          nudge-bottom="3"
          :close-on-content-click="false"
        >
          <template #activator="{ props: activatorProps }">
            <v-badge
              :content="filterBadgeCount"
              :model-value="filterBadgeCount > 0"
              bordered
            >
              <v-btn
                variant="text"
                v-bind="activatorProps"
                :prepend-icon="$globals.icons.filter"
              >
                {{ $t("general.filter") }}
              </v-btn>
            </v-badge>
          </template>
          <v-card>
            <v-list>
              <v-list-item
                :prepend-icon="preferences.orderDirection === 'asc' ? $globals.icons.sortCalendarDescending : $globals.icons.sortCalendarAscending"
                :title="preferences.orderDirection === 'asc' ? $t('general.sort-descending') : $t('general.sort-ascending')"
                @click="reverseSort"
              />
              <v-divider />
              <v-list-item
                v-for="option, idx in eventTypeFilterState"
                :key="idx"
                :active="option.checked"
                :color="option.checked ? 'primary' : undefined"
                @click="toggleEventTypeOption(option.value)"
              >
                <template #prepend>
                  <v-icon>
                    {{ option.icon }}
                  </v-icon>
                </template>
                <v-list-item-title>
                  {{ option.label }}
                </v-list-item-title>
              </v-list-item>
            </v-list>
          </v-card>
        </v-menu>
      </v-col>
    </v-row>
    <div
      v-if="timelineEvents.length"
      id="timeline-container"
      height="fit-content"
      width="100%"
      class="px-1"
      :style="maxHeight ? `max-height: ${maxHeight}; overflow-y: auto;` : ''"
    >
      <v-timeline
        :density="$vuetify.display.smAndDown ? ($vuetify.display.xs ? 'compact' : 'comfortable') : undefined"
        justify="center"
        class="timeline"
      >
        <RecipeTimelineItem
          v-for="(event, index) in timelineEvents"
          :key="event.id"
          :event="event"
          :recipe="recipes.get(event.recipeId)"
          :show-recipe-cards="showRecipeCards"
          :width="$vuetify.display.smAndDown ? '100%' : undefined"
          @update="updateTimelineEvent(index, $event)"
          @delete="deleteTimelineEvent(index)"
        />
      </v-timeline>
      <div
        v-if="hasMore && !loading"
        class="d-flex justify-center py-6"
      >
        <v-btn
          variant="outlined"
          color="primary"
          @click="loadMore"
        >
          Load More ({{ timelineEvents.length }} / {{ totalEvents }})
        </v-btn>
      </div>
    </div>
    <v-card
      v-else-if="!loading"
      class="mt-2"
    >
      <v-card-title class="justify-center pa-9">
        {{ $t("recipe.timeline-no-events-found-try-adjusting-filters") }}
      </v-card-title>
    </v-card>
    <div
      v-if="loading"
      class="mb-3 text-center"
    >
      <AppLoader
        :loading="loading"
        :waiting-text="$t('general.loading-events')"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { whenever } from "@vueuse/core";
import RecipeTimelineItem from "./RecipeTimelineItem.vue";
import type { TimelineEventEdit } from "./RecipeTimelineContextMenu.vue";
import { useTimelinePreferences } from "~/composables/use-users/preferences";
import { useTimelineEventTypes } from "~/composables/recipes/use-recipe-timeline-events";
import { alert } from "~/composables/use-toast";
import { useUserApi } from "~/composables/api";
import type { RecipeSummary, RecipeTimelineEventOut, TimelineEventType } from "~/lib/api/types/recipe";

interface Props {
  modelValue?: boolean;
  queryFilter: string;
  maxHeight?: number | string;
  showRecipeCards?: boolean;
}

const props = withDefaults(defineProps<Props>(), {
  modelValue: false,
  maxHeight: undefined,
  showRecipeCards: false,
});

const api = useUserApi();
const i18n = useI18n();
const preferences = useTimelinePreferences();
const { eventTypeOptions } = useTimelineEventTypes();
const loading = ref(true);
const ready = ref(false);

const page = ref(1);
const perPage = 20;
const hasMore = ref(true);
const totalEvents = ref(0);
let initSeq = 0;

const timelineEvents = ref([] as RecipeTimelineEventOut[]);
const recipes = new Map<string, RecipeSummary>();
const filterBadgeCount = computed(() => eventTypeOptions.value.length - preferences.value.types.length);
const eventTypeFilterState = computed(() => {
  return eventTypeOptions.value.map((option) => {
    return {
      ...option,
      checked: preferences.value.types.includes(option.value),
    };
  });
});

whenever(
  () => props.modelValue,
  () => {
    initializeTimelineEvents();
  },
);

// Preferences
function reverseSort() {
  if (loading.value) {
    return;
  }

  preferences.value.orderDirection = preferences.value.orderDirection === "asc" ? "desc" : "asc";
  initializeTimelineEvents();
}

function toggleEventTypeOption(option: TimelineEventType) {
  if (loading.value) {
    return;
  }

  const index = preferences.value.types.indexOf(option);
  if (index === -1) {
    preferences.value.types.push(option);
  }
  else {
    preferences.value.types.splice(index, 1);
  }

  initializeTimelineEvents();
}

// Timeline Actions
async function updateTimelineEvent(index: number, edit: TimelineEventEdit) {
  const eventId = timelineEvents.value[index].id;
  const { response } = await api.recipes.updateTimelineEvent(eventId, edit.event);
  if (response?.status !== 200) {
    alert.error(i18n.t("events.something-went-wrong") as string);
    return;
  }

  const updatedEvent = response.data;
  if (edit.image) {
    try {
      const { data } = await api.recipes.updateTimelineEventImage(eventId, edit.image.file, edit.image.fileName);
      if (!data) {
        throw new Error("Failed to upload image");
      }
      updatedEvent.image = data.image;
    }
    catch (error) {
      console.error("Failed to upload image for timeline event:", error);
      timelineEvents.value[index] = updatedEvent;
      alert.error(i18n.t("events.something-went-wrong") as string);
      return;
    }
  }

  // Update the local event data to reflect the changes in the UI
  timelineEvents.value[index] = updatedEvent;

  alert.success(i18n.t("events.event-updated") as string);
}

async function deleteTimelineEvent(index: number) {
  const { response } = await api.recipes.deleteTimelineEvent(timelineEvents.value[index].id);
  if (response?.status !== 200) {
    alert.error(i18n.t("events.something-went-wrong") as string);
    return;
  }

  timelineEvents.value.splice(index, 1);
  alert.success(i18n.t("events.event-deleted") as string);
}

async function getRecipes(recipeIds: string[]): Promise<RecipeSummary[]> {
  if (!recipeIds.length) {
    return [];
  }

  const qf = "id IN [" + recipeIds.map(id => `"${id}"`).join(", ") + "]";
  const { data } = await api.recipes.getAll(1, -1, { queryFilter: qf });
  return data?.items || [];
}

async function updateRecipes(events: RecipeTimelineEventOut[]) {
  const recipeIds: string[] = [];
  events.forEach((event) => {
    if (recipeIds.includes(event.recipeId) || recipes.has(event.recipeId)) {
      return;
    }

    recipeIds.push(event.recipeId);
  });

  const results = await getRecipes(recipeIds);
  results.forEach((result) => {
    if (!result?.id) {
      return;
    }
    recipes.set(result.id, result);
  });
}

async function scrollTimelineEvents(seq: number) {
  const orderBy = "timestamp";
  const orderDirection = preferences.value.orderDirection === "asc" ? "asc" : "desc";

  const eventTypeValue = `["${preferences.value.types.join("\", \"")}"]`;
  const queryFilter = `(${props.queryFilter}) AND eventType IN ${eventTypeValue}`;

  const response = await api.recipes.getAllTimelineEvents(page.value, perPage, { orderBy, orderDirection, queryFilter });
  if (seq !== initSeq) {
    return;
  }
  page.value += 1;
  if (!response?.data) {
    hasMore.value = false;
    return;
  }

  const apiTotal = typeof response.data.total === "number" ? response.data.total : null;
  if (apiTotal !== null) {
    totalEvents.value = apiTotal;
  }
  const events = response.data.items;
  if (events.length < perPage || (apiTotal !== null && timelineEvents.value.length + events.length >= apiTotal)) {
    hasMore.value = false;
    if (!events.length) {
      return;
    }
  }

  // fetch recipes
  if (props.showRecipeCards) {
    await updateRecipes(events);
  }
  if (seq !== initSeq) {
    return;
  }

  // this is set last so Vue knows to re-render
  timelineEvents.value.push(...events);
}

async function initializeTimelineEvents() {
  const seq = ++initSeq;
  loading.value = true;
  ready.value = false;

  page.value = 1;
  hasMore.value = true;
  totalEvents.value = 0;
  timelineEvents.value = [];
  await scrollTimelineEvents(seq);

  if (seq === initSeq) {
    ready.value = true;
    loading.value = false;
  }
}

async function loadMore() {
  if (!hasMore.value || loading.value) {
    return;
  }
  const seq = initSeq;
  loading.value = true;
  try {
    await scrollTimelineEvents(seq);
  }
  finally {
    if (seq === initSeq) {
      loading.value = false;
    }
  }
}

// preload events
initializeTimelineEvents();

const screenBuffer = 0.25;

function handleDocumentScroll() {
  if (!hasMore.value || loading.value) {
    return;
  }
  const timelineContainerElement = document.getElementById("timeline-container");
  if (timelineContainerElement) {
    const { clientHeight, scrollHeight } = timelineContainerElement;
    if (scrollHeight > clientHeight) {
      return;
    }
  }
  const bottomOfWindow = document.documentElement.scrollTop + window.innerHeight >= document.documentElement.offsetHeight - (window.innerHeight * screenBuffer);
  if (bottomOfWindow) {
    void loadMore();
  }
}

onMounted(() => {
  document.onscroll = handleDocumentScroll;
});

onUnmounted(() => {
  if (document.onscroll === handleDocumentScroll) {
    document.onscroll = null;
  }
});
</script>
