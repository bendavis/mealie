<template>
  <BaseDialog
    v-model="open"
    :title="$t(item ? 'freezer.edit' : 'freezer.add')"
    :loading="saving"
    :submit-disabled="!canSave"
    can-submit
    disable-submit-on-enter
    :submit-text="$t('general.save')"
    keep-open
    @submit="save"
  >
    <div class="pa-4">
      <v-text-field v-model="name" :label="$t('freezer.item-name')" maxlength="150" required />
      <v-autocomplete
        v-model="foodId"
        :items="foods"
        item-title="name"
        item-value="id"
        :label="$t('freezer.food')"
        :hint="$t('freezer.food-hint')"
        persistent-hint
        clearable
        @update:model-value="selectFood"
      />
      <v-text-field
        v-model="amount"
        :label="$t('freezer.amount')"
        :placeholder="$t('freezer.amount-example')"
        maxlength="80"
      />
      <v-combobox
        v-model="location"
        :items="locations"
        :label="$t('freezer.location')"
        :placeholder="$t('freezer.location-example')"
        maxlength="80"
        required
      />
      <v-text-field v-model="frozenOn" :label="$t('freezer.frozen-on')" type="date" />
      <v-alert v-if="failed" type="error" variant="tonal">
        {{ $t("freezer.save-error") }}
      </v-alert>
    </div>
  </BaseDialog>
</template>

<script setup lang="ts">
import { useUserApi } from "~/composables/api";
import { useFoodStore } from "~/composables/store";
import type { FreezerItemCreate, FreezerItemOut } from "~/lib/api/types/household";

const props = defineProps<{ item: FreezerItemOut | null; locations: string[] }>();
const emit = defineEmits<{ saved: [item: FreezerItemOut] }>();
const open = defineModel<boolean>({ required: true });
const api = useUserApi();
const { store: foods } = useFoodStore();

const name = ref("");
const foodId = ref<string | null>(null);
const amount = ref("");
const location = ref("");
const frozenOn = ref("");
const saving = ref(false);
const failed = ref(false);
const canSave = computed(() => Boolean(name.value.trim() && location.value?.trim() && !saving.value));

watch(open, (shown) => {
  if (!shown) return;
  name.value = props.item?.name ?? "";
  foodId.value = props.item?.foodId ?? null;
  amount.value = props.item?.amount ?? "";
  location.value = props.item?.location ?? "";
  frozenOn.value = props.item?.frozenOn ?? "";
  failed.value = false;
});

function selectFood(id: string | null) {
  if (!name.value.trim()) name.value = foods.value.find(food => food.id === id)?.name ?? "";
}

async function save() {
  if (!canSave.value) return;
  const locationName = location.value.trim();
  const payload: FreezerItemCreate = {
    name: name.value.trim(),
    foodId: foodId.value,
    location: props.locations.find(name => name.toLowerCase() === locationName.toLowerCase()) ?? locationName,
    amount: amount.value.trim(),
    frozenOn: frozenOn.value || null,
  };

  saving.value = true;
  failed.value = false;
  try {
    const { data } = props.item
      ? await api.households.updateFreezerItem(props.item.id, payload)
      : await api.households.addFreezerItem(payload);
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
