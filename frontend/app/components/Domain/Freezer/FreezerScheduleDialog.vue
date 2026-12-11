<template>
  <BaseDialog
    v-model="open"
    :title="$t(item?.pullDate ? 'freezer.edit-plan' : 'freezer.plan')"
    :loading="saving"
    :submit-disabled="!valid"
    can-submit
    disable-submit-on-enter
    :submit-text="$t('general.save')"
    keep-open
    @submit="save()"
  >
    <div class="pa-4">
      <p v-if="item" class="font-weight-medium mb-3">
        {{ [item.name, item.amount, item.location].filter(Boolean).join(" · ") }}
      </p>
      <v-text-field
        v-if="!linked"
        v-model="cookDate"
        :label="$t('freezer.cook-date')"
        type="date"
        required
      />
      <p v-else-if="cookDate" class="mb-4">
        {{ $t("freezer.cooks-on", { date: $d(parseISO(cookDate), "short") }) }}
      </p>
      <p v-else class="mb-4">
        {{ $t("freezer.meal-date-required") }}
      </p>
      <v-select
        v-model="preset"
        :items="presets"
        :label="$t('freezer.thaw-preset')"
        @update:model-value="applyPreset"
      />
      <v-text-field
        v-model="days"
        :label="$t('freezer.thaw-days')"
        type="number"
        min="0"
        max="30"
        step="1"
        required
        @update:model-value="preset = 'custom'"
      />
      <p v-if="preview" class="font-weight-medium mb-3" aria-live="polite">
        {{ $t(leadTime === 0 ? "freezer.from-frozen-on" : "freezer.pull-on", { date: $d(preview, "short") }) }}
      </p>
      <p class="text-body-2 text-medium-emphasis">
        {{ $t("freezer.thaw-note") }}
      </p>
      <div class="d-flex flex-wrap ga-3 mt-2 text-body-2">
        <a href="https://www.govinfo.gov/content/pkg/GOVPUB-A110-PURL-gpo127393/pdf/GOVPUB-A110-PURL-gpo127393.pdf" target="_blank" rel="noopener noreferrer">{{ $t("freezer.usda") }}</a>
        <a href="https://www.fda.gov/food/buy-store-serve-safe-food/selecting-and-serving-fresh-and-frozen-seafood-safely" target="_blank" rel="noopener noreferrer">{{ $t("freezer.fda") }}</a>
      </div>
      <v-alert v-if="failed" type="error" variant="tonal" class="mt-3">
        {{ $t("freezer.save-error") }}
      </v-alert>
    </div>
    <template #custom-card-action>
      <v-btn
        v-if="item?.cookDate || item?.mealPlanId"
        :disabled="saving"
        variant="text"
        @click="save(true)"
      >
        {{ $t("freezer.clear-plan") }}
      </v-btn>
    </template>
  </BaseDialog>
</template>

<script setup lang="ts">
import { isValid, parseISO, subDays } from "date-fns";
import { useUserApi } from "~/composables/api";
import type { FreezerItemOut, FreezerScheduleUpdate } from "~/lib/api/types/household";

const props = defineProps<{
  item: FreezerItemOut | null;
  meal?: { id: number; date: string } | null;
}>();

const emit = defineEmits<{ saved: [item: FreezerItemOut] }>();
const open = defineModel<boolean>({ required: true });
const api = useUserApi();
const { t } = useI18n();

const guidance = [
  { value: "frozen", days: 0 },
  { value: "small", days: 1 },
  { value: "seafood", days: 1 },
  { value: "large", days: 2 },
  { value: "custom", days: null },
] as const;
const presets = computed(() => guidance.map(({ value }) => ({ value, title: t(`freezer.thaw-${value}`) })));
const preset = ref<string | null>(null);
const cookDate = ref("");
const days = ref("");
const saving = ref(false);
const failed = ref(false);
const linked = computed(() => props.meal?.id ?? props.item?.mealPlanId);
const leadTime = computed(() => Number(days.value));
const preview = computed(() => {
  const parsed = parseISO(cookDate.value);
  if (!days.value.trim() || !isValid(parsed) || !Number.isInteger(leadTime.value) || leadTime.value < 0 || leadTime.value > 30) {
    return null;
  }
  const result = subDays(parsed, leadTime.value);
  return result.getFullYear() >= 1 && result.getFullYear() <= 9999 ? result : null;
});
const valid = computed(() => Boolean(props.item && preview.value && !saving.value));

watch(open, (shown) => {
  if (!shown) return;
  cookDate.value = props.meal?.date ?? props.item?.cookDate ?? "";
  days.value = props.item?.cookDate && props.item.thawDays !== null ? String(props.item.thawDays) : "";
  preset.value = days.value ? "custom" : null;
  failed.value = false;
});

function applyPreset(value: string | null) {
  const presetDays = guidance.find(option => option.value === value)?.days;
  if (presetDays != null) days.value = String(presetDays);
}

async function save(clear = false) {
  if (!props.item || saving.value || (!clear && !valid.value)) return;

  const payload: FreezerScheduleUpdate = clear ? {} : { thawDays: leadTime.value };
  if (!clear) {
    if (linked.value) payload.mealPlanId = linked.value;
    else payload.cookDate = cookDate.value;
  }
  saving.value = true;
  failed.value = false;
  try {
    const { data } = await api.households.scheduleFreezerItem(props.item.id, payload);
    if (data) {
      emit("saved", data);
      open.value = false;
    }
    else failed.value = true;
  }
  finally {
    saving.value = false;
  }
}
</script>
