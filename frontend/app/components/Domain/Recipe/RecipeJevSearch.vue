<template>
  <v-dialog v-model="open" max-width="650">
    <template #activator="{ props }">
      <v-btn v-bind="props" variant="tonal" color="primary" density="comfortable">
        {{ $t("jev.search") }}
      </v-btn>
    </template>
    <v-card>
      <v-card-title>{{ $t("jev.search") }}</v-card-title>
      <v-card-text>
        <p class="mb-4">
          {{ $t("jev.search-description") }}
        </p>
        <v-form @submit.prevent="search">
          <v-text-field
            v-model="prompt"
            :label="$t('jev.search-label')"
            :placeholder="$t('jev.search-example')"
            :disabled="loading"
            maxlength="500"
            autofocus
          />
          <v-btn type="submit" color="primary" :loading="loading" :disabled="!prompt.trim()">
            {{ $t("search.search") }}
          </v-btn>
        </v-form>
        <v-alert v-if="error" type="error" class="mt-4">
          {{ error }}
        </v-alert>
        <template v-if="results">
          <p v-if="!results.length" class="mt-4">
            {{ $t("jev.no-recipes") }}
          </p>
          <v-list v-else class="mt-4">
            <v-list-item
              v-for="result in results.slice(0, visibleCount)"
              :key="result.slug"
              :title="result.name"
              :to="`/g/${groupSlug}/r/${result.slug}`"
              @click="open = false"
            >
              <template #append>
                {{ $t("jev.match", { probability: formatPercent(result.probability) }) }}
              </template>
            </v-list-item>
          </v-list>
          <v-btn v-if="results.length > visibleCount" variant="text" @click="visibleCount += pageSize">
            {{ $t("jev.more-results") }}
          </v-btn>
        </template>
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
import type { JevRecipeMatch } from "~/lib/api/types/ai";
import { useJevApi } from "~/lib/api/user/jev";

defineProps<{ groupSlug: string }>();
const i18n = useI18n();
const api = useJevApi();
const pageSize = 25;
const open = ref(false);
const prompt = ref("");
const loading = ref(false);
const error = ref("");
const results = ref<JevRecipeMatch[] | null>(null);
const visibleCount = ref(pageSize);

function formatPercent(score: number) {
  return new Intl.NumberFormat(i18n.locale.value, { style: "percent", maximumFractionDigits: 1 }).format(score);
}

async function search() {
  const query = prompt.value.trim();
  if (!query || loading.value) return;
  loading.value = true;
  results.value = null;
  error.value = "";
  visibleCount.value = pageSize;
  try {
    results.value = await api.search(query);
  }
  catch (err) {
    const detail = (err as { data?: { detail?: unknown } }).data?.detail;
    error.value = typeof detail === "string" ? detail : i18n.t("jev.search-error");
  }
  finally {
    loading.value = false;
  }
}
</script>
