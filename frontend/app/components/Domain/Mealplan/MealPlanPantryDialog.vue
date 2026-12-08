<template>
  <v-dialog v-model="open" max-width="650">
    <v-card :title="$t('jev.pantry-plan')">
      <v-card-text>
        <v-form @submit.prevent="run">
          <v-text-field v-model="startDate" :label="$t('jev.first-dinner-date')" type="date" required />
          <v-text-field
            v-model="prompt"
            :label="$t('jev.pantry-prompt')"
            :placeholder="$t('jev.pantry-example')"
            maxlength="500"
          />
          <v-text-field
            v-model.number="maxMinutes"
            :label="$t('jev.pantry-max-time')"
            type="number"
            min="1"
            max="1440"
          />
          <v-btn type="submit" color="primary" :loading="loading" :disabled="!startDate">
            {{ $t("jev.find-dinners") }}
          </v-btn>
        </v-form>

        <v-alert v-if="error" class="mt-4" type="error">
          {{ error }}
        </v-alert>

        <div v-if="result" class="mt-4">
          <p v-if="!result.openDates.length">
            {{ $t("jev.no-open-dinners") }}
          </p>
          <p v-else-if="!result.pantryAvailable">
            {{ $t("jev.no-stocked-foods") }}
          </p>
          <p v-else-if="!result.suggestions.length">
            {{ $t("jev.no-pantry-matches") }}
          </p>
          <v-list v-else>
            <v-list-item
              v-for="suggestion in result.suggestions"
              :key="suggestion.date"
              :title="suggestion.name"
              :subtitle="`${suggestion.date} · ${formatPercent(suggestion.probability)}`"
            >
              <div class="mt-1 text-body-small">
                {{ $t("jev.pantry-in-stock", { foods: suggestion.pantryFoods.join(", ") }) }}
              </div>
              <div v-if="suggestion.lowStockFoods.length" class="text-body-small">
                {{ $t("jev.pantry-low-stock", { foods: suggestion.lowStockFoods.join(", ") }) }}
              </div>
              <template #append>
                <v-btn
                  variant="tonal"
                  :disabled="added.has(suggestion.date)"
                  :loading="adding === suggestion.date"
                  @click="add(suggestion)"
                >
                  {{ $t(added.has(suggestion.date) ? "jev.dinner-added" : "general.add") }}
                </v-btn>
              </template>
            </v-list-item>
          </v-list>
        </div>
      </v-card-text>
      <v-card-actions>
        <v-spacer />
        <v-btn @click="open = false">
          {{ $t("general.close") }}
        </v-btn>
      </v-card-actions>
    </v-card>
  </v-dialog>
</template>

<script setup lang="ts">
import { format } from "date-fns";
import { useUserApi } from "~/composables/api";
import type { JevPantryPlanOut, JevPantrySuggestion } from "~/lib/api/types/ai";
import { useJevApi } from "~/lib/api/user/jev";

const open = defineModel<boolean>({ required: true });
const emit = defineEmits<{ added: [] }>();
const i18n = useI18n();
const api = useJevApi();
const userApi = useUserApi();
const startDate = ref(format(new Date(), "yyyy-MM-dd"));
const prompt = ref("");
const maxMinutes = ref<number | "">("");
const result = ref<JevPantryPlanOut | null>(null);
const error = ref("");
const loading = ref(false);
const adding = ref("");
const added = ref(new Set<string>());

function formatPercent(score: number) {
  return new Intl.NumberFormat(i18n.locale.value, { style: "percent" }).format(score);
}

async function run() {
  if (!startDate.value || loading.value || adding.value) return;
  loading.value = true;
  result.value = null;
  error.value = "";
  added.value.clear();
  try {
    result.value = await api.pantryPlan({
      startDate: startDate.value,
      prompt: prompt.value.trim(),
      maxMinutes: maxMinutes.value || null,
    });
  }
  catch {
    error.value = i18n.t("jev.pantry-plan-error");
  }
  finally {
    loading.value = false;
  }
}

async function add(suggestion: JevPantrySuggestion) {
  if (adding.value || added.value.has(suggestion.date)) return;
  adding.value = suggestion.date;
  error.value = "";
  try {
    const { response } = await userApi.mealplans.createOne({
      date: suggestion.date,
      entryType: "dinner",
      recipeId: suggestion.recipeId,
    });
    if (response?.status !== 201) {
      error.value = i18n.t("jev.pantry-add-error");
      return;
    }
    added.value.add(suggestion.date);
    emit("added");
  }
  catch {
    error.value = i18n.t("jev.pantry-add-error");
  }
  finally {
    adding.value = "";
  }
}
</script>
