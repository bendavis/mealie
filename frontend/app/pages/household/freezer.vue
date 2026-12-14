<template>
  <v-container class="narrow-container">
    <header class="mise-page-head mt-2">
      <h1 class="mise-page-title">
        {{ $t("freezer.title") }}
      </h1>
      <v-btn color="primary" :prepend-icon="$globals.icons.createAlt" @click="editItem(null)">
        {{ $t("freezer.add") }}
      </v-btn>
    </header>

    <div v-if="items.length" class="freezer-filters mb-3">
      <v-text-field
        v-model="search"
        :label="$t('freezer.search')"
        :prepend-inner-icon="$globals.icons.search"
        variant="outlined"
        density="comfortable"
        hide-details
        clearable
      />
      <v-select
        v-model="location"
        :items="locations"
        :label="$t('freezer.location')"
        variant="outlined"
        density="comfortable"
        hide-details
        clearable
      />
    </div>
    <v-progress-linear v-if="loading" indeterminate color="primary" />
    <v-alert v-else-if="failed" type="error" variant="tonal">
      {{ $t("freezer.load-error") }}
      <v-btn variant="text" @click="load">
        {{ $t("freezer.retry") }}
      </v-btn>
    </v-alert>
    <v-alert v-else-if="!filtered.length" type="info" variant="tonal">
      {{ $t(items.length ? "freezer.no-matches" : "freezer.empty") }}
    </v-alert>

    <v-card v-if="filtered.length" variant="outlined">
      <v-list :aria-label="$t('freezer.inventory')" class="py-0">
        <template v-for="(item, index) in filtered" :key="item.id">
          <v-divider v-if="index" />
          <v-list-item class="py-3">
            <v-list-item-title class="text-wrap font-weight-medium">
              {{ item.name }}
            </v-list-item-title>
            <div class="text-body-2 text-medium-emphasis">
              {{ [item.location, item.amount, item.frozenOn && $t("freezer.frozen-on-date", { date: $d(parseISO(item.frozenOn), "short") })].filter(Boolean).join(" · ") }}
            </div>
            <div v-if="item.pullDate" class="d-flex align-center flex-wrap ga-2 mt-1">
              <span class="text-body-2">
                {{ $t(item.thawDays ? "freezer.pull-on" : "freezer.from-frozen-on", { date: $d(parseISO(item.pullDate), "short") }) }}
              </span>
              <v-chip v-if="item.pullDate <= today" :color="item.pullDate === today ? 'primary' : 'warning'" size="small">
                {{ $t(item.pullDate === today ? "freezer.due-today" : "freezer.overdue") }}
              </v-chip>
            </div>
            <p v-if="item.cookDate && item.thawDays" class="text-body-2 text-medium-emphasis mb-0">
              {{ $t("freezer.cooks-on", { date: $d(parseISO(item.cookDate), "short") }) }}
            </p>
            <p v-if="item.mealPlanId && !item.cookDate" class="text-body-2 mt-1">
              {{ $t("freezer.meal-date-required") }}
            </p>
            <div class="d-flex flex-wrap ga-2 mt-2">
              <v-btn size="small" variant="tonal" @click="planItem(item)">
                {{ $t(item.pullDate ? "freezer.edit-plan" : "freezer.plan") }}
              </v-btn>
              <v-btn size="small" variant="text" @click="editItem(item)">
                {{ $t("general.edit") }}
              </v-btn>
              <v-btn size="small" variant="text" @click="confirmPull(item)">
                {{ $t("freezer.take-out") }}
              </v-btn>
            </div>
          </v-list-item>
        </template>
      </v-list>
    </v-card>

    <FreezerItemDialog v-model="editOpen" :item="selected" :locations="locations" @saved="updateItem" />
    <FreezerScheduleDialog v-model="planOpen" :item="selected" @saved="updateItem" />
    <BaseDialog
      v-model="pullOpen"
      :title="$t('freezer.take-out')"
      :submit-text="$t('freezer.take-out')"
      can-submit
      :loading="pulling"
      :submit-disabled="pulling"
      keep-open
      @submit="pull"
    >
      <p v-if="selected">
        {{ $t("freezer.take-out-confirm", selected) }}
      </p>
      <v-alert v-if="pullFailed" type="error" variant="tonal" class="mt-3">
        {{ $t("freezer.save-error") }}
      </v-alert>
    </BaseDialog>
  </v-container>
</template>

<script setup lang="ts">
import { format, parseISO } from "date-fns";
import FreezerItemDialog from "~/components/Domain/Freezer/FreezerItemDialog.vue";
import FreezerScheduleDialog from "~/components/Domain/Freezer/FreezerScheduleDialog.vue";
import { useUserApi } from "~/composables/api";
import type { FreezerItemOut } from "~/lib/api/types/household";

definePageMeta({ middleware: ["auth"] });

const { t } = useI18n();
useSeoMeta({ title: t("freezer.title") });
const api = useUserApi();
const items = ref<FreezerItemOut[]>([]);
const loading = ref(true);
const failed = ref(false);
const search = ref("");
const location = ref<string | null>(null);
const selected = ref<FreezerItemOut | null>(null);
const editOpen = ref(false);
const planOpen = ref(false);
const pullOpen = ref(false);
const pulling = ref(false);
const pullFailed = ref(false);
const today = format(new Date(), "yyyy-MM-dd");
const locations = computed(() => [...new Set(items.value.map(item => item.location))].sort());
const filtered = computed(() => {
  const query = search.value?.trim().toLowerCase() ?? "";
  return items.value.filter(item => (!location.value || item.location === location.value)
    && [item.name, item.location, item.amount].some(value => value.toLowerCase().includes(query)))
    .sort((a, b) => (a.pullDate ?? "9999").localeCompare(b.pullDate ?? "9999") || a.name.localeCompare(b.name));
});

async function load() {
  loading.value = true;
  const { data } = await api.households.getFreezerItems();
  failed.value = !data;
  items.value = data ?? [];
  loading.value = false;
}

function updateItem(item: FreezerItemOut) {
  items.value = [...items.value.filter(existing => existing.id !== item.id), item];
  if (location.value && !locations.value.includes(location.value)) location.value = null;
}

function editItem(item: FreezerItemOut | null) {
  selected.value = item;
  editOpen.value = true;
}

function planItem(item: FreezerItemOut) {
  selected.value = item;
  planOpen.value = true;
}

function confirmPull(item: FreezerItemOut) {
  selected.value = item;
  pullFailed.value = false;
  pullOpen.value = true;
}

async function pull() {
  if (!selected.value || pulling.value) return;
  pulling.value = true;
  pullFailed.value = false;
  try {
    const { data } = await api.households.takeOutFreezerItem(selected.value.id);
    if (data) {
      items.value = items.value.filter(item => item.id !== data.id);
      if (location.value && !locations.value.includes(location.value)) location.value = null;
      pullOpen.value = false;
    }
    else pullFailed.value = true;
  }
  finally {
    pulling.value = false;
  }
}

onMounted(load);
</script>

<style scoped>
.freezer-filters {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 14rem), 1fr));
  gap: 0.75rem;
}
</style>
