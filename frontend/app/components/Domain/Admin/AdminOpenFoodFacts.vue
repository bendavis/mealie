<template>
  <section>
    <BaseCardSectionTitle
      class="pb-0"
      :icon="$globals.icons.api"
      :title="$t('settings.open-food-facts.title')"
    />
    <v-card class="mb-4 pa-4">
      <p class="mb-3">
        {{ $t('settings.open-food-facts.description') }}
      </p>
      <p v-if="loaded" class="text-body-2 mb-2" role="status">
        {{ $t(configured ? 'settings.open-food-facts.connected' : 'settings.open-food-facts.disconnected') }}
      </p>
      <v-form v-if="loaded" @submit.prevent="save">
        <v-checkbox
          v-model="useAccessToken"
          :label="$t('settings.open-food-facts.use-access-token')"
          :disabled="saving"
          hide-details
          density="compact"
          @update:model-value="credential = ''"
        />
        <v-text-field
          v-model="credential"
          :label="$t(useAccessToken ? 'settings.open-food-facts.access-token' : 'settings.open-food-facts.password')"
          :disabled="saving"
          type="password"
          autocomplete="off"
          density="compact"
          variant="outlined"
        />
        <div class="d-flex ga-2 flex-wrap">
          <v-btn type="submit" color="primary" :disabled="!credential.trim()" :loading="saving">
            {{ $t(configured ? 'general.update' : 'settings.open-food-facts.connect') }}
          </v-btn>
          <v-btn v-if="configured" variant="outlined" :disabled="saving" @click="disconnect">
            {{ $t('settings.open-food-facts.disconnect') }}
          </v-btn>
        </div>
      </v-form>
      <v-alert v-if="error" type="error" class="mt-3">
        {{ error }}
      </v-alert>
    </v-card>
  </section>
</template>

<script setup lang="ts">
import type { OpenFoodFactsSettingsOut, OpenFoodFactsSettingsUpdate } from "~/lib/api/types/ai";

const { $axios } = useNuxtApp();
const { t } = useI18n();
const endpoint = "/api/admin/open-food-facts";
const credential = ref("");
const useAccessToken = ref(false);
const configured = ref(false);
const loaded = ref(false);
const saving = ref(false);
const error = ref("");

onMounted(async () => {
  try {
    const { data } = await $axios.get<OpenFoodFactsSettingsOut>(endpoint);
    configured.value = data.configured;
    loaded.value = true;
  }
  catch {
    error.value = t("settings.open-food-facts.load-error");
  }
});

async function save() {
  if (saving.value || !credential.value.trim()) return;
  const body: OpenFoodFactsSettingsUpdate = {
    credential: credential.value,
    credentialType: useAccessToken.value ? "access_token" : "password",
  };
  saving.value = true;
  error.value = "";
  try {
    const { data } = await $axios.put<OpenFoodFactsSettingsOut>(endpoint, body);
    configured.value = data.configured;
    credential.value = "";
  }
  catch (failure) {
    const detail = (failure as { response?: { data?: { detail?: unknown } } }).response?.data?.detail;
    error.value = typeof detail === "string" ? detail : t("settings.open-food-facts.save-error");
  }
  finally {
    saving.value = false;
  }
}

async function disconnect() {
  saving.value = true;
  error.value = "";
  try {
    const { data } = await $axios.delete<OpenFoodFactsSettingsOut>(endpoint);
    configured.value = data.configured;
    credential.value = "";
  }
  catch {
    error.value = t("settings.open-food-facts.disconnect-error");
  }
  finally {
    saving.value = false;
  }
}
</script>
