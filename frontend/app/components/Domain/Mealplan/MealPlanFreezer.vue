<template>
  <div v-if="pulls.length" class="mb-3">
    <v-card variant="tonal" color="primary" :title="$t('freezer.planner-pulls')" density="compact">
      <template #prepend>
        <v-icon :icon="$globals.icons.freezer" />
      </template>
      <v-card-text class="pt-0">
        <ul class="ps-4">
          <li v-for="item in pulls" :key="item.id">
            <NuxtLink to="/household/freezer">
              {{ item.name }}
            </NuxtLink>
            <span> · {{ item.location }} · {{ pullLabel(item) }}</span>
          </li>
        </ul>
      </v-card-text>
    </v-card>
  </div>

  <BaseDialog v-model="open" :title="$t('freezer.planner-title')" :cancel-text="$t('general.close')" width="680">
    <div class="pa-4">
      <v-select
        v-if="choices.length"
        v-model="mealId"
        :items="choices"
        :label="$t('freezer.planner-meal')"
      />
      <v-progress-linear v-if="loadingOptions" indeterminate color="primary" />
      <v-alert v-else-if="optionsFailed" type="error" variant="tonal">
        {{ $t("freezer.load-error") }}
        <v-btn variant="text" @click="loadOptions">
          {{ $t("freezer.retry") }}
        </v-btn>
      </v-alert>
      <v-alert v-else-if="!choices.length || !options.length" type="info" variant="tonal">
        {{ $t(choices.length ? "freezer.planner-no-matches" : "freezer.planner-empty") }}
      </v-alert>
      <template v-else>
        <p class="text-body-2 mb-3">
          {{ $t("freezer.planner-choice") }}
        </p>
        <v-card v-for="(option, index) in options" :key="index" variant="outlined" class="mb-3">
          <v-card-text>
            <h3 class="text-subtitle-1 font-weight-medium">
              {{ option.display || option.name }}
            </h3>
            <div v-for="item in option.freezerItems" :key="item.id" class="package-row my-2">
              <div>
                <div class="font-weight-medium">
                  {{ item.name }}
                </div>
                <div class="text-body-2">
                  {{ [item.location, item.amount].filter(Boolean).join(" · ") }}
                </div>
                <div v-if="item.mealPlanId === mealId" class="text-body-2 text-primary">
                  {{ item.pullDate ? pullLabel(item) : $t("freezer.planned") }}
                </div>
              </div>
              <v-btn variant="tonal" size="small" color="primary" @click="plan(item)">
                {{ $t(item.mealPlanId === mealId ? "freezer.edit-plan" : "freezer.use") }}
              </v-btn>
            </div>
            <v-btn size="small" variant="outlined" :disabled="bought.has(index)" @click="startBuy(option, index)">
              {{ $t(bought.has(index) ? "freezer.buy-added" : "freezer.buy") }}
            </v-btn>
          </v-card-text>
        </v-card>
      </template>
      <v-autocomplete
        v-if="meal && otherPackages.length"
        :model-value="null"
        :items="otherPackages"
        :label="$t('freezer.choose-package')"
        density="comfortable"
        variant="outlined"
        hide-details
        class="mt-4"
        @update:model-value="choosePackage"
      />
      <v-btn class="mt-2" variant="text" to="/household/freezer">
        {{ $t("freezer.inventory") }}
      </v-btn>
    </div>
  </BaseDialog>

  <FreezerScheduleDialog v-model="scheduleOpen" :item="selectedItem" :meal="meal" @saved="refresh" />
  <BaseDialog
    v-model="buyOpen"
    :title="$t('freezer.buy')"
    :submit-text="$t('general.add')"
    :submit-disabled="!listId || shopping"
    :loading="shopping"
    can-submit
    keep-open
    @submit="addToShoppingList"
  >
    <div class="pa-4">
      <p v-if="buyOption" class="mb-3">
        {{ buyOption.display || buyOption.name }}
      </p>
      <v-progress-linear v-if="loadingLists" indeterminate color="primary" />
      <v-select
        v-else-if="shoppingLists?.length"
        v-model="listId"
        :items="shoppingLists"
        item-value="id"
        item-title="name"
        :label="$t('shopping-list.shopping-list')"
      />
      <v-alert v-else-if="shoppingLists" type="info" variant="tonal">
        {{ $t("freezer.no-shopping-lists") }}
        <v-btn variant="text" to="/shopping-lists">
          {{ $t("shopping-list.shopping-lists") }}
        </v-btn>
      </v-alert>
      <v-alert v-if="buyFailed" type="error" variant="tonal">
        {{ $t("freezer.save-error") }}
      </v-alert>
    </div>
  </BaseDialog>
</template>

<script setup lang="ts">
import { format, parseISO } from "date-fns";
import FreezerScheduleDialog from "~/components/Domain/Freezer/FreezerScheduleDialog.vue";
import { useUserApi } from "~/composables/api";
import { useAddToShoppingListDialog } from "~/composables/shopping-list-page/use-add-to-shopping-list-dialog";
import type { FreezerItemOut, FreezerMealIngredientOut } from "~/lib/api/types/household";
import type { PlanEntryOut } from "~/lib/api/types/meal-plan";

const props = defineProps<{
  meals: PlanEntryOut[];
  range: { start: Date; end: Date };
}>();

const open = defineModel<boolean>({ required: true });
const { d, t } = useI18n();
const api = useUserApi();
const { shoppingLists, getShoppingLists } = useAddToShoppingListDialog();

const items = ref<FreezerItemOut[]>([]);
const mealId = ref<number | null>(null);
const options = ref<FreezerMealIngredientOut[]>([]);
const loadingOptions = ref(false);
const optionsFailed = ref(false);
const scheduleOpen = ref(false);
const selectedItem = ref<FreezerItemOut | null>(null);
const buyOption = ref<FreezerMealIngredientOut | null>(null);
const buyIndex = ref(0);
const buyOpen = ref(false);
const buyFailed = ref(false);
const loadingLists = ref(false);
const listId = ref<string | null>(null);
const bought = ref(new Set<number>());
const shopping = ref(false);

const start = computed(() => format(props.range.start, "yyyy-MM-dd"));
const end = computed(() => format(props.range.end, "yyyy-MM-dd"));
const pulls = computed(() => items.value.filter(item => item.pullDate && item.pullDate >= start.value && item.pullDate <= end.value)
  .sort((a, b) => a.pullDate!.localeCompare(b.pullDate!)));
const plannedMeals = computed(() => props.meals.filter(meal =>
  meal.recipe && !meal.endDate && !("cooked" in meal && meal.cooked) && meal.date >= start.value && meal.date <= end.value));
const choices = computed(() => plannedMeals.value.map(meal => ({
  value: meal.id,
  title: `${d(parseISO(meal.date), "short")} · ${meal.recipe?.name}`,
})));
const meal = computed(() => plannedMeals.value.find(entry => entry.id === mealId.value));
const otherPackages = computed(() => {
  const matchedIds = new Set(options.value.flatMap(option => option.freezerItems.map(item => item.id)));
  return items.value
    .filter(item => !matchedIds.has(item.id)
      && (item.mealPlanId === mealId.value || (!item.mealPlanId && !item.cookDate)))
    .map(item => ({ value: item.id, title: [item.name, item.location, item.amount].filter(Boolean).join(" · ") }));
});

function pullLabel(item: FreezerItemOut) {
  if (!item.pullDate) return "";
  return t(item.thawDays ? "freezer.pull-on" : "freezer.from-frozen-on", { date: d(parseISO(item.pullDate), "short") });
}

async function loadInventory() {
  const { data } = await api.households.getFreezerItems();
  if (data) items.value = data;
}

let optionsRequest = 0;
async function loadOptions() {
  const request = ++optionsRequest;
  optionsFailed.value = false;
  if (!open.value || mealId.value === null) {
    options.value = [];
    loadingOptions.value = false;
    return;
  }
  loadingOptions.value = true;
  const { data } = await api.households.getFreezerMealOptions(mealId.value);
  if (request !== optionsRequest) return;
  options.value = data ?? [];
  optionsFailed.value = !data;
  loadingOptions.value = false;
}

watch([open, choices], ([shown]) => {
  if (shown && !choices.value.some(option => option.value === mealId.value)) {
    mealId.value = choices.value[0]?.value ?? null;
  }
});
watch([open, mealId], () => {
  bought.value.clear();
  void loadOptions();
});
watch(() => props.meals, () => void loadInventory());
onMounted(loadInventory);

function plan(item: FreezerItemOut) {
  selectedItem.value = item;
  scheduleOpen.value = true;
}

function choosePackage(id: string | null) {
  const item = items.value.find(item => item.id === id);
  if (item) plan(item);
}

function refresh(updated: FreezerItemOut) {
  items.value = [...items.value.filter(item => item.id !== updated.id), updated];
  void loadOptions();
}

async function startBuy(option: FreezerMealIngredientOut, index: number) {
  buyOption.value = option;
  buyIndex.value = index;
  listId.value = shoppingLists.value?.[0]?.id ?? null;
  buyFailed.value = false;
  buyOpen.value = true;
  loadingLists.value = true;
  await getShoppingLists();
  loadingLists.value = false;
  buyFailed.value = !shoppingLists.value;
  listId.value = shoppingLists.value?.[0]?.id ?? null;
}

async function addToShoppingList() {
  const option = buyOption.value;
  if (!option || !listId.value || shopping.value) return;
  shopping.value = true;
  buyFailed.value = false;
  try {
    const { data } = await api.shopping.items.createOne({
      shoppingListId: listId.value,
      foodId: option.foodId,
      quantity: option.quantity,
      unitId: option.unitId,
    });
    if (data) {
      bought.value.add(buyIndex.value);
      buyOpen.value = false;
    }
    else buyFailed.value = true;
  }
  finally {
    shopping.value = false;
  }
}
</script>

<style scoped>
.package-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 0.5rem;
}
</style>
