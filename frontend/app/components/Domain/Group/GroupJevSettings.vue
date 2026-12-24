<template>
  <v-card variant="outlined">
    <v-card-title>{{ $t("jev.settings-title") }}</v-card-title>
    <v-card-text>
      <p class="mb-4">
        {{ $t("jev.settings-description") }}
      </p>
      <div class="d-flex align-center flex-wrap ga-2 mb-4">
        <v-chip
          :color="configured ? 'success' : undefined"
          :prepend-icon="configured ? $globals.icons.checkboxMarkedCircle : $globals.icons.alertCircle"
          variant="tonal"
          label
        >
          {{ configured ? $t("jev.key-saved") : $t("jev.no-key-saved") }}
        </v-chip>
        <v-btn
          v-if="configured"
          variant="outlined"
          size="small"
          :loading="testing"
          :disabled="saving"
          @click="test"
        >
          {{ $t("jev.test-key") }}
        </v-btn>
      </div>
      <v-alert
        v-if="testResult"
        :type="testResult.success ? 'success' : 'error'"
        variant="tonal"
        density="compact"
        class="mb-4"
      >
        {{ testResult.message }}
      </v-alert>
      <v-form @submit.prevent="save(key.trim())">
        <v-text-field
          v-model="key"
          type="password"
          autocomplete="new-password"
          :label="configured ? $t('jev.replace-key') : $t('jev.api-key')"
          :disabled="saving"
        />
        <div class="d-flex flex-wrap ga-2">
          <v-btn type="submit" color="primary" :loading="saving" :disabled="!key.trim()">
            {{ $t("general.save") }}
          </v-btn>
          <v-btn v-if="configured" variant="text" :disabled="saving" @click="save(null)">
            {{ $t("jev.remove-key") }}
          </v-btn>
        </div>
      </v-form>
    </v-card-text>
  </v-card>
</template>

<script setup lang="ts">
import { alert } from "~/composables/use-toast";
import { useJevApi } from "~/lib/api/user/jev";

const { configured } = defineProps<{ configured: boolean }>();
const emit = defineEmits<{ saved: [] }>();
const i18n = useI18n();
const api = useJevApi();
const key = ref("");
const saving = ref(false);
const testing = ref(false);
const testResult = ref<{ success: boolean; message: string } | null>(null);

async function save(value: string | null) {
  if (saving.value || value === "") return;
  saving.value = true;
  testResult.value = null;
  try {
    await api.setKey(value);
    key.value = "";
    emit("saved");
    alert.success(i18n.t("settings.settings-updated"));
  }
  catch {
    alert.error(i18n.t("settings.settings-update-failed"));
  }
  finally {
    saving.value = false;
  }
}

async function test() {
  testing.value = true;
  testResult.value = null;
  try {
    await api.testKey();
    testResult.value = { success: true, message: i18n.t("jev.key-works") };
  }
  catch (err: any) {
    testResult.value = { success: false, message: err?.data?.detail || i18n.t("jev.key-test-failed") };
  }
  finally {
    testing.value = false;
  }
}
</script>
