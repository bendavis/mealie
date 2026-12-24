<template>
  <div v-if="providerSettings">
    <BaseCardSectionTitle v-if="!hideHeader" :title="$t('group.ai-provider-settings.ai-provider-settings')">
      <template v-if="noDefaultProviderWarning" #append-title>
        <v-tooltip location="bottom" color="warning">
          <template #activator="{ props: tooltipProps }">
            <v-icon v-bind="tooltipProps" size="small" color="warning" class="ms-2">
              {{ $globals.icons.alert }}
            </v-icon>
          </template>
          <span>{{ $t('group.ai-provider-settings.no-default-provider-warning') }}</span>
        </v-tooltip>
      </template>
    </BaseCardSectionTitle>
    <v-card-text v-if="!hideHeader" class="pt-0 pb-10 px-0">
      {{ $t("group.ai-provider-settings.ai-provider-settings-description") }}
    </v-card-text>

    <v-row class="mb-4">
      <v-col cols="12">
        <v-autocomplete
          v-model="local.defaultProviderId"
          :label="$t('group.ai-provider-settings.default-provider')"
          :items="local.providers"
          item-title="name"
          item-value="id"
          :item-props="providerItemProps"
          clearable
          hide-details
          density="compact"
          variant="outlined"
        />
        <v-card-subtitle class="mt-1">
          {{ $t("group.ai-provider-settings.default-provider-description") }}
        </v-card-subtitle>
      </v-col>
      <v-col cols="12">
        <v-autocomplete
          v-model="local.audioProviderId"
          :label="$t('group.ai-provider-settings.audio-provider')"
          :items="local.providers"
          item-title="name"
          item-value="id"
          :item-props="providerItemProps"
          clearable
          hide-details
          density="compact"
          variant="outlined"
        />
        <v-card-subtitle class="mt-1">
          {{ $t("group.ai-provider-settings.audio-provider-description") }}
        </v-card-subtitle>
      </v-col>
      <v-col cols="12">
        <v-autocomplete
          v-model="local.imageProviderId"
          :label="$t('group.ai-provider-settings.image-provider')"
          :items="local.providers"
          item-title="name"
          item-value="id"
          :item-props="providerItemProps"
          clearable
          hide-details
          density="compact"
          variant="outlined"
        />
        <v-card-subtitle class="mt-1">
          {{ $t("group.ai-provider-settings.image-provider-description") }}
        </v-card-subtitle>
      </v-col>
      <v-col cols="12">
        <v-checkbox
          v-model="local.enrichNonAiImports"
          :disabled="!local.defaultProviderId"
          :label="$t('group.ai-provider-settings.enrich-non-ai-imports')"
          hide-details
          density="compact"
          color="primary"
        />
        <v-card-subtitle class="ml-3">
          {{ $t("group.ai-provider-settings.enrich-non-ai-imports-description") }}
        </v-card-subtitle>
      </v-col>
    </v-row>

    <GroupAIProviderDialog
      v-model="dialogOpen"
      :provider-id="editingProviderId ?? undefined"
      @create="(data) => $emit('create', data)"
      @update="(id, data) => $emit('update', id, data)"
    />

    <BaseCardSectionTitle
      :title="$t('group.ai-provider-settings.providers')"
      size="medium"
      class="pt-2"
    >
      <template #append-title>
        <BaseButton
          :text="$t('group.ai-provider-settings.create-provider')"
          class="ms-auto my-2"
          create
          small
          @click="openCreate"
        />
      </template>
    </BaseCardSectionTitle>

    <v-card
      v-for="provider in local.providers"
      :key="provider.id"
      variant="tonal"
      class="pa-0 mb-4"
    >
      <div class="d-flex align-center flex-wrap">
        <v-card-text class="flex-grow-1">
          <div class="font-weight-medium">
            {{ provider.name }}
          </div>
          <div v-if="describeProvider(provider.id)" class="text-caption text-medium-emphasis">
            {{ describeProvider(provider.id) }}
          </div>
        </v-card-text>
        <div class="d-flex align-center ms-auto pe-2">
          <v-btn
            variant="outlined"
            size="small"
            class="me-2"
            :loading="testingId === provider.id"
            :disabled="testingId !== null"
            @click="testProvider(provider.id)"
          >
            {{ $t('group.ai-provider-settings.test-connection') }}
          </v-btn>
          <BaseButtonGroup
            :buttons="[
              {
                icon: $globals.icons.edit,
                text: $t('general.edit'),
                event: 'edit',
              },
              {
                icon: $globals.icons.delete,
                text: $t('general.delete'),
                event: 'delete',
              },
            ]"
            @edit="openEdit(provider.id)"
            @delete="$emit('delete', provider.id)"
          />
        </div>
      </div>
      <v-alert
        v-if="testResults[provider.id]"
        :type="testResults[provider.id]!.success ? 'success' : 'error'"
        variant="tonal"
        density="compact"
        class="mx-4 mb-4"
      >
        {{ testResults[provider.id]!.message }}
      </v-alert>
    </v-card>
  </div>
</template>

<script setup lang="ts">
import { useAIProviders } from "~/composables/use-ai-providers";
import type { AIProviderCreate, AIProviderOut, AIProviderUpdate } from "~/lib/api/types/group";
import type { AIProviderSettingsOut } from "~/lib/api/types/user";

const providerSettings = defineModel<AIProviderSettingsOut>({ required: true });

const props = withDefaults(defineProps<{
  hideHeader?: boolean;
}>(), {
  hideHeader: false,
});

const { hideHeader } = toRefs(props);

const local = reactive({ ...providerSettings.value });
watch(local, (newVal) => { providerSettings.value = { ...newVal }; });
// Sync back when the parent refreshes after create/update/delete
watch(providerSettings, (newVal) => { if (newVal) Object.assign(local, newVal); });

const noDefaultProviderWarning = computed(
  () => local.providers.length > 0 && !local.defaultProviderId,
);

defineEmits<{
  (e: "create", data: AIProviderCreate): void;
  (e: "update", id: string, data: AIProviderUpdate): void;
  (e: "delete", id: string): void;
}>();

const dialogOpen = ref(false);
const editingProviderId = ref<string | null>(null);

function openCreate() {
  editingProviderId.value = null;
  dialogOpen.value = true;
}

function openEdit(id: string) {
  editingProviderId.value = id;
  dialogOpen.value = true;
}

const i18n = useI18n();
const { getOne, testSavedOne } = useAIProviders();

// The settings only carry provider names, so fetch each provider to show what it actually is.
const details = reactive<Record<string, AIProviderOut | null>>({});
watch(
  () => local.providers,
  async (providers) => {
    await Promise.all(providers.map(async ({ id }) => {
      const { data } = await getOne(id);
      details[id] = data ?? null;
    }));
  },
  { immediate: true },
);

function providerHost(baseUrl: string | null | undefined): string {
  if (!baseUrl) return "api.openai.com";
  try {
    return new URL(baseUrl).host;
  }
  catch {
    return baseUrl;
  }
}

function describeProvider(id: string): string {
  const provider = details[id];
  if (!provider) return "";
  return `${i18n.t("group.ai-provider-settings.model")}: ${provider.model} · ${providerHost(provider.baseUrl)}`;
}

function providerItemProps(item: { id: string }) {
  return { subtitle: describeProvider(item.id) || undefined };
}
const testingId = ref<string | null>(null);
const testResults = reactive<Record<string, { success: boolean; message: string } | null>>({});

// Tests what's saved, so the result says whether features using this provider will work right now.
async function testProvider(id: string) {
  testingId.value = id;
  testResults[id] = null;
  try {
    const { data, error } = await testSavedOne(id);
    if (!data) {
      const detail = error?.response?.data?.detail;
      testResults[id] = {
        success: false,
        message: typeof detail === "string" ? detail : i18n.t("group.ai-provider-settings.test-connection-failed"),
      };
      return;
    }
    if (!data.success) {
      testResults[id] = {
        success: false,
        message: data.message || i18n.t("group.ai-provider-settings.test-connection-failed"),
      };
      return;
    }
    let message = i18n.t("group.ai-provider-settings.test-connection-succeeded");
    if (typeof data.supportsImages === "boolean") {
      message += data.supportsImages
        ? ` — ${i18n.t("group.ai-provider-settings.supports-images")}`
        : ` — ${i18n.t("group.ai-provider-settings.text-only-provider")}`;
    }
    testResults[id] = { success: true, message };
  }
  finally {
    testingId.value = null;
  }
}
</script>
