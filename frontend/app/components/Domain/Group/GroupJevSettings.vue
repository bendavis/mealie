<template>
  <v-card variant="outlined">
    <v-card-title>{{ $t("jev.settings-title") }}</v-card-title>
    <v-card-text>
      <p class="mb-4">
        {{ $t("jev.settings-description") }}
      </p>
      <v-form @submit.prevent="save(key.trim())">
        <v-text-field
          v-model="key"
          type="password"
          autocomplete="new-password"
          :label="$t('jev.api-key')"
          :placeholder="configured ? $t('jev.key-saved') : undefined"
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

async function save(value: string | null) {
  if (saving.value || value === "") return;
  saving.value = true;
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
</script>
