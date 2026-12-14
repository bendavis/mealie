<template>
  <v-container
    fluid
    class="narrow-container"
  >
    <!-- Image -->
    <BasePageTitle divider>
      <template #header>
        <v-img
          width="100%"
          max-height="200"
          max-width="150"
          src="/svgs/admin-site-settings.svg"
        />
      </template>
      <template #title>
        {{ $t("settings.site-settings") }}
      </template>
    </BasePageTitle>

    <!-- Bug Report -->
    <BaseDialog
      v-model="bugReportDialog"
      bottom-sheet
      :title="$t('settings.bug-report')"
      :width="800"
      :icon="$globals.icons.github"
    >
      <v-card-text>
        <div class="pb-4">
          {{ $t('settings.bug-report-information') }}
        </div>
        <v-textarea
          v-model="bugReportText"
          variant="outlined"
          rows="18"
          readonly
        />
        <div
          class="d-flex justify-end"
          style="gap: 5px"
        >
          <BaseButton
            color="gray"
            secondary
            target="_blank"
            href="https://github.com/mealie-recipes/mealie/issues/new/choose"
          >
            <template #icon>
              {{ $globals.icons.github }}
            </template>
            {{ $t('settings.tracker') }}
          </BaseButton>
          <AppButtonCopy
            :copy-text="bugReportText"
            color="info"
            :icon="false"
          />
        </div>
      </v-card-text>
    </BaseDialog>

    <div class="d-flex justify-end">
      <BaseButton
        color="info"
        @click="
          bugReportDialog = true;
        "
      >
        <template #icon>
          {{ $globals.icons.github }}
        </template>
        {{ $t('settings.bug-report') }}
      </BaseButton>
    </div>

    <!-- Configuration -->
    <section>
      <BaseCardSectionTitle
        class="pb-0"
        :icon="$globals.icons.cog"
        :title="$t('settings.configuration')"
      />
      <v-card class="mb-4">
        <template
          v-for="(check, idx) in simpleChecks"
          :key="`list-item-${idx}`"
        >
          <v-list-item :title="check.text">
            <template #prepend>
              <v-icon :color="check.color" class="opacity-100">
                {{ check.icon }}
              </v-icon>
            </template>
            <v-list-item-subtitle class="wrap-word">
              {{ check.status ? check.successText : check.errorText }}
            </v-list-item-subtitle>
          </v-list-item>
          <v-divider />
        </template>
      </v-card>
    </section>

    <section class="mt-4">
      <BaseCardSectionTitle
        class="pb-0"
        :icon="$globals.icons.api"
        :title="$t('settings.mcp.title')"
      />
      <v-card class="mb-4 pa-4">
        <v-switch
          :model-value="mcpSettings.enabled"
          :label="$t('settings.mcp.enabled')"
          :disabled="mcpSaving || (!!mcpSettings.configuration_error && !mcpSettings.enabled)"
          :loading="mcpSaving"
          @update:model-value="saveMcp"
        />
        <v-alert v-if="mcpSettings.configuration_error" type="warning">
          {{ mcpSettings.configuration_error }}
        </v-alert>
        <v-text-field
          v-if="mcpSettings.url"
          :label="$t('settings.mcp.url')"
          :model-value="mcpSettings.url"
          readonly
          variant="outlined"
          density="compact"
        />
        <p class="text-caption mb-0">
          {{ $t('settings.mcp.disable-warning') }}
        </p>
        <v-divider class="my-4" />
        <v-radio-group
          :model-value="mcpSettings.ask_ai_provider"
          :label="$t('settings.ask-ai.provider')"
          :disabled="mcpSaving || !mcpLoaded"
          density="compact"
          inline
          @update:model-value="saveAskAi"
        >
          <v-radio
            v-for="provider in askAiProviders"
            :key="provider.value"
            :label="provider.title"
            :value="provider.value"
          />
        </v-radio-group>
        <v-checkbox
          :model-value="mcpSettings.acp_owner_only"
          :label="$t('settings.ask-ai.owner-only')"
          :hint="$t('settings.ask-ai.owner-only-hint')"
          :disabled="mcpSaving || !mcpLoaded"
          density="compact"
          persistent-hint
          @update:model-value="saveAcpOwnerOnly"
        />
        <template v-if="mcpSettings.ask_ai_provider !== 'api'">
          <v-alert v-if="!mcpSettings.acp_scope_configured" type="info" class="mb-3">
            {{ $t('settings.ask-ai.scope-setup') }}
            <v-btn
              :disabled="mcpSaving"
              class="mt-2"
              variant="tonal"
              @click="saveAcpOwnerOnly(mcpSettings.acp_owner_only)"
            >
              {{ $t('settings.ask-ai.scope-save') }}
            </v-btn>
          </v-alert>
          <v-alert v-if="mcpSettings.acp_configuration_error" type="warning" class="mb-3">
            {{ mcpSettings.acp_configuration_error }}
          </v-alert>
          <p class="mb-2">
            {{ $t('settings.ask-ai.agent-status', [$t(`settings.ask-ai.status.${mcpSettings.acp_status}`)]) }}
          </p>
          <div class="d-flex align-center flex-wrap ga-2 mb-3">
            <v-btn
              color="primary"
              variant="flat"
              :loading="acpLoginLoading"
              :disabled="mcpSaving || acpLogin.status === 'running'"
              @click="startAcpLogin"
            >
              Sign In to {{ activeProviderLabel }}
            </v-btn>
            <v-btn :loading="mcpSaving" variant="tonal" @click="restartAskAi">
              {{ $t('settings.ask-ai.restart') }}
            </v-btn>
          </div>

          <!-- In-Site ACP Login Flow -->
          <v-card
            v-if="acpLogin.status !== 'idle'"
            variant="outlined"
            class="pa-4 mb-3"
          >
            <div class="d-flex align-center justify-space-between ga-2 mb-2">
              <span class="text-subtitle-2 font-weight-bold">
                {{ acpLogin.status === "succeeded" ? "Signed In!" : acpLogin.status === "failed" ? "Sign-In Failed" : `Signing in to ${activeProviderLabel}...` }}
              </span>
              <v-btn
                v-if="acpLogin.status === 'running'"
                size="x-small"
                variant="text"
                @click="cancelAcpLogin"
              >
                Cancel
              </v-btn>
            </div>

            <v-alert
              v-if="acpLogin.status === 'succeeded'"
              type="success"
              variant="tonal"
              density="compact"
              class="mb-2"
            >
              Authentication succeeded and the ACP agent has been restarted. You can open Kitchen Assistant now.
            </v-alert>

            <v-alert
              v-else-if="acpLogin.status === 'failed'"
              type="error"
              variant="tonal"
              density="compact"
              class="mb-2"
            >
              {{ acpLogin.error || "Sign-in did not complete." }}
            </v-alert>

            <template v-if="acpLogin.status === 'running'">
              <div
                v-if="acpLogin.url"
                class="mb-3"
              >
                <div class="text-caption text-medium-emphasis mb-1">
                  1. Open the sign-in page in a new tab:
                </div>
                <v-btn
                  :href="acpLogin.url"
                  target="_blank"
                  rel="noopener noreferrer"
                  color="primary"
                  variant="tonal"
                  size="small"
                >
                  Open Sign-In Page ↗
                </v-btn>
              </div>
              <div
                v-else
                class="text-body-2 text-medium-emphasis mb-2"
              >
                Starting sign-in session…
              </div>

              <div
                v-if="acpLogin.device_code"
                class="mb-3"
              >
                <div class="text-caption text-medium-emphasis mb-1">
                  2. Enter this one-time code on the sign-in page:
                </div>
                <div class="d-flex align-center ga-2">
                  <code class="text-h6 font-weight-bold px-3 py-1 rounded border">{{ acpLogin.device_code }}</code>
                  <v-btn
                    size="x-small"
                    variant="outlined"
                    @click="copyDeviceCode"
                  >
                    {{ deviceCodeCopied ? "Copied ✓" : "Copy" }}
                  </v-btn>
                </div>
              </div>

              <div
                v-if="acpLogin.needs_code && acpLogin.url"
                class="mt-3"
              >
                <div class="text-caption text-medium-emphasis mb-1">
                  2. After signing in, paste the authorization code (or callback URL) here:
                </div>
                <div class="d-flex align-center ga-2">
                  <v-text-field
                    v-model="acpLoginCodeInput"
                    placeholder="Paste authorization code or callback URL…"
                    variant="outlined"
                    density="compact"
                    hide-details
                    @keydown.enter.prevent="submitAcpLoginCode"
                  />
                  <v-btn
                    color="primary"
                    variant="flat"
                    :loading="acpCodeSubmitting"
                    :disabled="!acpLoginCodeInput.trim()"
                    @click="submitAcpLoginCode"
                  >
                    Submit
                  </v-btn>
                </div>
              </div>
            </template>

            <details
              v-if="acpLogin.output"
              class="mt-3"
            >
              <summary class="text-caption text-medium-emphasis cursor-pointer">
                CLI Output
              </summary>
              <pre class="text-caption mt-2 pa-2 rounded bg-surface-variant overflow-x-auto" style="white-space: pre-wrap;">{{ acpLogin.output }}</pre>
            </details>
          </v-card>

          <p class="text-caption text-medium-emphasis mb-0">
            {{ $t('settings.ask-ai.login-help') }}
            <code class="text-wrap">docker compose exec --user root mealie mealie-acp-login {{ mcpSettings.ask_ai_provider }}</code>
          </p>
        </template>
        <template v-else>
          <p class="text-body-2 mb-2">
            API mode uses your group's configured AI Provider (OpenAI, OpenRouter, Ollama, or any OpenAI-compatible endpoint).
          </p>
          <v-btn
            variant="tonal"
            color="primary"
            to="/group"
          >
            Configure API Providers in Group Settings →
          </v-btn>
        </template>
        <v-alert v-if="mcpError" type="error" class="mt-3">
          {{ mcpError }}
        </v-alert>
      </v-card>
    </section>

    <AdminOpenFoodFacts />

    <!-- AI Providers (OpenAI / OpenRouter / Ollama) & Jev API Keys -->
    <section
      v-if="group?.aiProviderSettings"
      class="mt-6"
    >
      <BaseCardSectionTitle
        class="pt-2"
        :icon="$miseIcons.sparkles"
        :title="$t('group.ai-provider-settings.ai-provider-settings')"
      />
      <v-card variant="outlined" class="pa-4 mb-4">
        <v-form ref="refSiteAISettingsForm" @submit.prevent="handleSiteAISettingsSubmit">
          <GroupAIProviderSettingsEditor
            v-model="group.aiProviderSettings"
            hide-header
            @create="handleCreateProvider"
            @update="handleUpdateProvider"
            @delete="handleDeleteProvider"
          />
          <div class="d-flex pt-2">
            <BaseButton type="submit" edit class="ml-auto">
              {{ $t("general.update") }}
            </BaseButton>
          </div>
        </v-form>
      </v-card>

      <GroupJevSettings
        :configured="group.aiProviderSettings?.jevConfigured ?? false"
        @saved="groupActions.refresh"
      />
    </section>

    <!-- Email -->
    <section>
      <BaseCardSectionTitle
        class="pt-2"
        :icon="$globals.icons.email"
        :title="$t('user.email')"
      />
      <v-alert
        border="start"
        :border-color="appConfig.emailReady ? 'success' : 'error'"
        variant="text"
        elevation="2"
      >
        <template #prepend>
          <v-icon :color="appConfig.emailReady ? 'success' : 'warning'">
            {{ appConfig.emailReady ? $globals.icons.checkboxMarkedCircle : $globals.icons.alertCircle }}
          </v-icon>
        </template>
        <div class="font-weight-medium">
          {{ $t('settings.email-configuration-status') }}
        </div>
        <div>
          {{ appConfig.emailReady ? $t('settings.ready') : $t('settings.not-ready') }}
        </div>
        <div>
          <v-text-field
            v-model="state.address"
            class="mr-4"
            :label="$t('user.email')"
            :rules="[validators.email]"
          />
          <BaseButton
            color="info"
            variant="elevated"
            :disabled="!appConfig.emailReady || !validEmail"
            :loading="state.loading"
            class="opacity-100"
            @click="testEmail"
          >
            <template #icon>
              {{ $globals.icons.email }}
            </template>
            {{ $t("general.test") }}
          </BaseButton>
          <template v-if="state.tested">
            <v-divider class="my-x mt-6" />
            <v-card-text class="px-0">
              <h4> {{ $t("settings.email-test-results") }}</h4>
              <span class="pl-4">
                {{ state.success ? $t('settings.succeeded') : $t('settings.failed') }}
              </span>
            </v-card-text>
          </template>
        </div>
      </v-alert>
    </section>

    <!-- Site Statistics -->
    <section>
      <BaseCardSectionTitle
        class="pt-2"
        :icon="$globals.icons.chart"
        :title="$t('settings.site-statistics')"
      />
      <div
        class="d-flex flex-wrap justify-center align-center"
        style="gap: 0.8rem"
      >
        <StatsCards
          v-for="(value, key) in adminStats"
          :key="`${key}-${value}`"
          :min-width="$vuetify.display.xs ? '100%' : '158'"
          :icon="getAdminStatsIcon(key)"
          :to="getAdminStatsTo(key)"
        >
          <template #title>
            {{ getAdminStatsTitle(key) }}
          </template>
          <template #value>
            {{ value }}
          </template>
        </StatsCards>
      </div>
    </section>

    <!-- General App Info -->
    <section class="mt-4">
      <BaseCardSectionTitle
        class="pb-0"
        :icon="$globals.icons.cog"
        :title="$t('settings.general-about')"
      />
      <v-card class="mb-4">
        <template v-if="appInfo && appInfo.length">
          <template
            v-for="(property, idx) in appInfo"
            :key="property.name"
          >
            <v-list-item
              :title="property.name"
              :prepend-icon="property.icon || $globals.icons.user"
            >
              <template v-if="property.slot === 'recipe-scraper'">
                <v-list-item-subtitle>
                  <a
                    class="text-primary"
                    target="_blank"
                    :href="`https://github.com/hhursev/recipe-scrapers/releases/tag/${property.value}`"
                  >
                    {{ property.value }}
                  </a>
                </v-list-item-subtitle>
              </template>
              <template v-else-if="property.slot === 'build'">
                <v-list-item-subtitle>
                  <a
                    class="text-primary"
                    target="_blank"
                    :href="`https://github.com/mealie-recipes/mealie/commit/${property.value}`"
                  >
                    {{ property.value }}
                  </a>
                </v-list-item-subtitle>
              </template>
              <template v-else-if="property.slot === 'version' && property.value !== 'develop' && property.value !== 'nightly'">
                <v-list-item-subtitle>
                  <a
                    class="text-primary"
                    target="_blank"
                    :href="`https://github.com/mealie-recipes/mealie/releases/tag/${property.value}`"
                  >
                    {{ property.value }}
                  </a>
                </v-list-item-subtitle>
              </template>
              <template v-else>
                <v-list-item-subtitle>
                  {{ property.value }}
                </v-list-item-subtitle>
              </template>
            </v-list-item>
            <v-divider
              v-if="appInfo && idx !== appInfo.length - 1"
              :key="`divider-${property.name}`"
            />
          </template>
        </template>
        <template v-else>
          <AppLoader />
        </template>
      </v-card>
    </section>
  </v-container>
</template>

<script setup lang="ts">
import { useIntervalFn } from "@vueuse/core";
import type { AskAiProvider, McpSettingRequest, McpSettingResponse } from "~/lib/api/types/ai";
import type { AIProviderCreate, AIProviderUpdate } from "~/lib/api/types/group";
import type { VForm } from "~/types/auto-forms";
import { useAdminApi, useUserApi } from "~/composables/api";
import { useGroupSelf } from "~/composables/use-groups";
import { useAIProviders } from "~/composables/use-ai-providers";
import { alert } from "~/composables/use-toast";
import { validators } from "~/composables/use-validators";
import { useAsyncKey } from "~/composables/use-utils";
import GroupAIProviderSettingsEditor from "~/components/Domain/Group/GroupAIProviderSettingsEditor.vue";
import GroupJevSettings from "~/components/Domain/Group/GroupJevSettings.vue";
import StatsCards from "~/components/global/StatsCards.vue";
import type { AppStatistics, CheckAppConfig } from "~/lib/api/types/admin";
import AdminOpenFoodFacts from "~/components/Domain/Admin/AdminOpenFoodFacts.vue";
import AppLoader from "~/components/global/AppLoader.vue";

interface SimpleCheck {
  id: string;
  text: string;
  status: boolean | undefined;
  successText: string;
  errorText: string;
  color: string;
  icon: string;
}

interface CheckApp extends CheckAppConfig {
  isSiteSecure?: boolean;
}

definePageMeta({
  layout: "admin",
});

// For some reason the layout is not set automatically, so we set it here,
// even though it's defined above in the page meta.
onMounted(() => {
  setPageLayout("admin");
  groupActions.refresh();
});

const { $globals, $axios } = useNuxtApp();
const i18n = useI18n();
const { group, actions: groupActions } = useGroupSelf();
const { createOne: createAIProvider, updateOne: updateAIProvider, deleteOne: deleteAIProvider } = useAIProviders();
const refSiteAISettingsForm = ref<VForm | null>(null);

async function handleSiteAISettingsSubmit() {
  if (!refSiteAISettingsForm.value?.validate() || !group.value?.aiProviderSettings) {
    return;
  }
  const data = await groupActions.updateAIProviderSettings();
  if (data) {
    alert.success(i18n.t("settings.settings-updated"));
  }
  else {
    alert.error(i18n.t("settings.settings-update-failed"));
  }
}

async function handleCreateProvider(data: AIProviderCreate) {
  const result = await createAIProvider(data);
  if (result.data) {
    await groupActions.refresh();
    alert.success(i18n.t("group.ai-provider-settings.provider-created"));
  }
  else {
    alert.error(i18n.t("group.ai-provider-settings.provider-create-failed"));
  }
}

async function handleUpdateProvider(id: string, data: AIProviderUpdate) {
  const result = await updateAIProvider(id, data);
  if (result.data) {
    await groupActions.refresh();
    alert.success(i18n.t("group.ai-provider-settings.provider-updated"));
  }
  else {
    alert.error(i18n.t("group.ai-provider-settings.provider-update-failed"));
  }
}

async function handleDeleteProvider(id: string) {
  const result = await deleteAIProvider(id);
  if (result.data) {
    await groupActions.refresh();
    alert.success(i18n.t("group.ai-provider-settings.provider-deleted"));
  }
  else {
    alert.error(i18n.t("group.ai-provider-settings.provider-delete-failed"));
  }
}

const state = reactive({
  loading: false,
  address: "",
  success: false,
  error: "",
  tested: false,
});

// Set page title
useSeoMeta({
  title: i18n.t("settings.site-settings"),
});

const appConfig = ref<CheckApp>({
  emailReady: true,
  baseUrlSet: true,
  isSiteSecure: true,
  isUpToDate: false,
  ldapReady: false,
  ldapDisabled: false,
  oidcReady: false,
  oidcDisabled: false,
  reverseProxyAuthReady: false,
  reverseProxyAuthDisabled: false,
});
const adminStats = ref<AppStatistics>({
  totalRecipes: 0,
  totalUsers: 0,
  totalHouseholds: 0,
  totalGroups: 0,
  uncategorizedRecipes: 0,
  untaggedRecipes: 0,
});
function isLocalHostOrHttps() {
  return window.location.hostname === "localhost" || window.location.protocol === "https:";
}
const api = useUserApi();
const adminApi = useAdminApi();
const askAiProviders = computed<Array<{ title: string; value: AskAiProvider }>>(() => [
  { title: i18n.t("settings.ask-ai.api"), value: "api" },
  { title: "ACP · Claude", value: "claude" },
  { title: "ACP · Codex", value: "codex" },
  { title: "ACP · Antigravity", value: "agy" },
]);
const mcpSettings = ref<McpSettingResponse>({
  enabled: false,
  url: null,
  configuration_error: null,
  ask_ai_provider: "api",
  acp_owner_only: false,
  acp_scope_configured: false,
  acp_status: "disabled",
  acp_configuration_error: null,
});
const mcpLoaded = ref(false);
const mcpSaving = ref(false);
const mcpError = ref("");
let mcpRequest = 0;

async function loadMcp() {
  if (mcpSaving.value) return;
  const request = ++mcpRequest;
  try {
    const response = await $axios.get<McpSettingResponse>("/api/admin/mcp");
    if (request !== mcpRequest) return;
    mcpSettings.value = response.data;
    mcpLoaded.value = true;
  }
  catch {
    if (request === mcpRequest) mcpError.value = i18n.t("settings.mcp.load-error");
  }
}

async function saveMcp(enabled: boolean | null) {
  if (enabled !== null) await saveMcpSettings({ enabled });
}

async function saveAskAi(askAiProvider: AskAiProvider) {
  await saveMcpSettings({ ask_ai_provider: askAiProvider });
}

async function saveAcpOwnerOnly(ownerOnly: boolean | null) {
  if (ownerOnly !== null) await saveMcpSettings({ acp_owner_only: ownerOnly });
}

async function saveMcpSettings(update: McpSettingRequest) {
  ++mcpRequest;
  mcpSaving.value = true;
  mcpError.value = "";
  try {
    const response = await $axios.put<McpSettingResponse>("/api/admin/mcp", update);
    mcpSettings.value = response.data;
  }
  catch (error) {
    const detail = (error as { response?: { data?: { detail?: unknown } } }).response?.data?.detail;
    mcpError.value = typeof detail === "string" ? detail : i18n.t("settings.mcp.save-error");
  }
  finally {
    mcpSaving.value = false;
  }
}

async function restartAskAi() {
  ++mcpRequest;
  mcpSaving.value = true;
  mcpError.value = "";
  try {
    const response = await $axios.post<McpSettingResponse>("/api/admin/mcp/ask-ai/restart");
    mcpSettings.value = response.data;
  }
  catch {
    mcpError.value = i18n.t("settings.ask-ai.restart-error");
  }
  finally {
    mcpSaving.value = false;
  }
}

interface AcpLoginStatus {
  provider: string | null;
  status: "idle" | "running" | "succeeded" | "failed";
  url: string | null;
  device_code: string | null;
  needs_code: boolean;
  output: string;
  error: string | null;
}

const acpLogin = ref<AcpLoginStatus>({
  provider: null,
  status: "idle",
  url: null,
  device_code: null,
  needs_code: false,
  output: "",
  error: null,
});
const acpLoginLoading = ref(false);
const acpCodeSubmitting = ref(false);
const acpLoginCodeInput = ref("");
const deviceCodeCopied = ref(false);

const activeProviderLabel = computed(() => {
  const match = askAiProviders.value.find(p => p.value === mcpSettings.value.ask_ai_provider);
  return match ? match.title.replace(/^ACP\s*·\s*/, "") : mcpSettings.value.ask_ai_provider;
});

async function pollAcpLogin() {
  if (acpLogin.value.status !== "running") return;
  try {
    const response = await $axios.get<AcpLoginStatus>("/api/admin/mcp/ask-ai/login");
    acpLogin.value = response.data;
    if (response.data.status === "succeeded") {
      void loadMcp();
    }
  }
  catch {
    // Non-blocking
  }
}

async function startAcpLogin() {
  if (mcpSettings.value.ask_ai_provider === "api") return;
  acpLoginLoading.value = true;
  mcpError.value = "";
  acpLoginCodeInput.value = "";
  try {
    const response = await $axios.post<AcpLoginStatus>("/api/admin/mcp/ask-ai/login/start", {
      provider: mcpSettings.value.ask_ai_provider,
    });
    acpLogin.value = response.data;
  }
  catch (error) {
    const detail = (error as { response?: { data?: { detail?: unknown } } }).response?.data?.detail;
    mcpError.value = typeof detail === "string" ? detail : "Could not start ACP sign-in.";
  }
  finally {
    acpLoginLoading.value = false;
  }
}

async function submitAcpLoginCode() {
  if (!acpLoginCodeInput.value.trim()) return;
  acpCodeSubmitting.value = true;
  mcpError.value = "";
  try {
    const response = await $axios.post<AcpLoginStatus>("/api/admin/mcp/ask-ai/login/code", {
      code: acpLoginCodeInput.value.trim(),
    });
    acpLogin.value = response.data;
    acpLoginCodeInput.value = "";
    if (response.data.status === "succeeded") {
      void loadMcp();
    }
  }
  catch (error) {
    const detail = (error as { response?: { data?: { detail?: unknown } } }).response?.data?.detail;
    mcpError.value = typeof detail === "string" ? detail : "Could not submit authorization code.";
  }
  finally {
    acpCodeSubmitting.value = false;
  }
}

async function cancelAcpLogin() {
  try {
    const response = await $axios.delete<AcpLoginStatus>("/api/admin/mcp/ask-ai/login");
    acpLogin.value = response.data;
  }
  catch {
    acpLogin.value.status = "idle";
  }
}

function copyDeviceCode() {
  if (!acpLogin.value.device_code) return;
  navigator.clipboard?.writeText(acpLogin.value.device_code);
  deviceCodeCopied.value = true;
  setTimeout(() => {
    deviceCodeCopied.value = false;
  }, 1500);
}

useIntervalFn(() => {
  if (mcpSettings.value.ask_ai_provider !== "api") void loadMcp();
  if (acpLogin.value.status === "running") void pollAcpLogin();
}, 2000);

const adminStatsText: { [key: string]: string } = {
  totalRecipes: i18n.t("general.recipes"),
  totalUsers: i18n.t("user.users"),
  totalHouseholds: i18n.t("household.households"),
  totalGroups: i18n.t("group.groups"),
  uncategorizedRecipes: i18n.t("settings.uncategorized-recipes"),
  untaggedRecipes: i18n.t("settings.untagged-recipes"),
};

function getAdminStatsTitle(key: string) {
  return adminStatsText[key] ?? key;
}

const adminStatsIcon: { [key: string]: string } = {
  totalRecipes: $globals.icons.primary,
  totalUsers: $globals.icons.user,
  totalHouseholds: $globals.icons.household,
  totalGroups: $globals.icons.group,
  uncategorizedRecipes: $globals.icons.categories,
  untaggedRecipes: $globals.icons.tags,
};

function getAdminStatsIcon(key: string) {
  return adminStatsIcon[key] ?? $globals.icons.primary;
}

const adminStatsTo = computed<{ [key: string]: string }>(() => {
  return {
    totalUsers: "/admin/manage/users",
    totalHouseholds: "/admin/manage/households",
    totalGroups: "/admin/manage/groups",
  };
});

function getAdminStatsTo(key: string) {
  return adminStatsTo.value[key] ?? undefined;
}

onMounted(async () => {
  await loadMcp();
  const { data } = await adminApi.about.checkApp();
  if (data) {
    appConfig.value = { ...data, isSiteSecure: false };
  }
  appConfig.value.isSiteSecure = isLocalHostOrHttps();
  const { data: adminData } = await adminApi.about.statistics();
  if (adminData) {
    adminStats.value = adminData;
  }
});
const goodIcon = $globals.icons.checkboxMarkedCircle;
const badIcon = $globals.icons.alert;
const warningIcon = $globals.icons.alertCircle;
const disabledIcon = $globals.icons.minusCircle;
const goodColor = "success";
const badColor = "error";
const warningColor = "warning";
const disabledColor = "grey";

// Auth providers (LDAP, OIDC) have three states rather than two: turned off
// entirely, enabled and fully configured, or enabled but missing configuration.
// When a provider is disabled its incomplete configuration isn't a problem, so
// it's reported neutrally instead of as a warning.
interface AuthProvider {
  id: string;
  // Acronyms such as LDAP and OIDC are shown as-is. Other names are translated.
  name: string;
  // Used in the check title when the name alone does not say that the check is about authentication
  title?: string;
  // The environment variable that turns the provider on
  envVar: string;
  ready: boolean;
  disabled: boolean;
}

function authCheckText({ name, title, ready, disabled }: AuthProvider): string {
  const provider = title ?? name;
  if (disabled) {
    return i18n.t("settings.auth-provider-disabled", { provider });
  }
  return ready
    ? i18n.t("settings.auth-provider-ready", { provider })
    : i18n.t("settings.auth-provider-not-ready", { provider });
}

function authCheckColor({ ready, disabled }: AuthProvider): string {
  if (disabled) {
    return disabledColor;
  }
  return ready ? goodColor : warningColor;
}

function authCheckIcon({ ready, disabled }: AuthProvider): string {
  if (disabled) {
    return disabledIcon;
  }
  return ready ? goodIcon : warningIcon;
}

function authProviderCheck(provider: AuthProvider): SimpleCheck {
  return {
    id: provider.id,
    text: authCheckText(provider),
    status: provider.ready,
    errorText: provider.disabled
      ? i18n.t("settings.auth-provider-disabled-text", { envVar: provider.envVar })
      : i18n.t("settings.auth-provider-error-text", { provider: provider.name }),
    successText: i18n.t("settings.auth-provider-success-text", { provider: provider.name }),
    color: authCheckColor(provider),
    icon: authCheckIcon(provider),
  };
}

const simpleChecks = computed<SimpleCheck[]>(() => {
  const data: SimpleCheck[] = [
    {
      id: "application-version",
      text: i18n.t("settings.application-version"),
      status: appConfig.value.isUpToDate,
      errorText: i18n.t("settings.application-version-error-text", [rawAppInfo.value.version, rawAppInfo.value.versionLatest]),
      successText: i18n.t("settings.mealie-is-up-to-date"),
      color: appConfig.value.isUpToDate ? goodColor : warningColor,
      icon: appConfig.value.isUpToDate ? goodIcon : warningIcon,
    },
    {
      id: "secure-site",
      text: i18n.t("settings.secure-site"),
      status: appConfig.value.isSiteSecure,
      errorText: i18n.t("settings.secure-site-error-text"),
      successText: i18n.t("settings.secure-site-success-text"),
      color: appConfig.value.isSiteSecure ? goodColor : badColor,
      icon: appConfig.value.isSiteSecure ? goodIcon : badIcon,
    },
    {
      id: "server-side-base-url",
      text: i18n.t("settings.server-side-base-url"),
      status: appConfig.value.baseUrlSet,
      errorText: i18n.t("settings.server-side-base-url-error-text"),
      successText: i18n.t("settings.server-side-base-url-success-text"),
      color: appConfig.value.baseUrlSet ? goodColor : badColor,
      icon: appConfig.value.baseUrlSet ? goodIcon : badIcon,
    },
    authProviderCheck({
      id: "ldap-ready",
      name: "LDAP",
      envVar: "LDAP_AUTH_ENABLED",
      ready: appConfig.value.ldapReady,
      disabled: appConfig.value.ldapDisabled,
    }),
    authProviderCheck({
      id: "oidc-ready",
      name: "OIDC",
      envVar: "OIDC_AUTH_ENABLED",
      ready: appConfig.value.oidcReady,
      disabled: appConfig.value.oidcDisabled,
    }),
    authProviderCheck({
      id: "reverse-proxy-auth-ready",
      name: i18n.t("settings.reverse-proxy"),
      title: i18n.t("settings.reverse-proxy-authentication"),
      envVar: "REVERSE_PROXY_AUTH_ENABLED",
      ready: appConfig.value.reverseProxyAuthReady,
      disabled: appConfig.value.reverseProxyAuthDisabled,
    }),
  ];
  return data;
});
async function testEmail() {
  state.loading = true;
  state.tested = false;
  const { data } = await api.email.test({ email: state.address });
  if (data) {
    if (data.success) {
      state.success = true;
    }
    else {
      state.error = data.error ?? "";
      state.success = false;
    }
  }
  state.loading = false;
  state.tested = true;
}
const validEmail = computed(() => {
  if (state.address === "") {
    return false;
  }
  const valid = validators.email(state.address);
  // Explicit bool check because validators.email sometimes returns a string
  if (valid === true) {
    return true;
  }
  return false;
});
// ============================================================
// General About Info
const rawAppInfo = ref({
  version: "null",
  versionLatest: "null",
});
function getAppInfo() {
  const { data: statistics } = useAsyncData(useAsyncKey(), async () => {
    const { data } = await adminApi.about.about();
    if (data) {
      rawAppInfo.value.version = data.version;
      rawAppInfo.value.versionLatest = data.versionLatest;
      const prettyInfo = [
        {
          slot: "version",
          name: i18n.t("about.version"),
          icon: $globals.icons.information,
          value: data.version,
        },
        {
          slot: "build",
          name: i18n.t("settings.build"),
          icon: $globals.icons.information,
          value: data.buildId,
        },
        {
          name: i18n.t("about.application-mode"),
          icon: $globals.icons.devTo,
          value: data.production ? i18n.t("about.production") : i18n.t("about.development"),
        },
        {
          name: i18n.t("about.demo-status"),
          icon: $globals.icons.testTube,
          value: data.demoStatus ? i18n.t("about.demo") : i18n.t("about.not-demo"),
        },
        {
          name: i18n.t("about.api-port"),
          icon: $globals.icons.api,
          value: data.apiPort,
        },
        {
          name: i18n.t("about.api-docs"),
          icon: $globals.icons.file,
          value: data.apiDocs ? i18n.t("general.enabled") : i18n.t("general.disabled"),
        },
        {
          name: i18n.t("about.database-type"),
          icon: $globals.icons.database,
          value: data.dbType,
        },
        {
          name: i18n.t("about.database-url"),
          icon: $globals.icons.database,
          value: data.dbUrl,
        },
        {
          name: i18n.t("about.default-group"),
          icon: $globals.icons.group,
          value: data.defaultGroup,
        },
        {
          name: i18n.t("about.default-household"),
          icon: $globals.icons.household,
          value: data.defaultHousehold,
        },
        {
          slot: "recipe-scraper",
          name: i18n.t("settings.recipe-scraper-version"),
          icon: $globals.icons.primary,
          value: data.recipeScraperVersion,
        },
      ];
      return prettyInfo;
    }
    return data;
  });
  return statistics;
}
const appInfo = getAppInfo();
const bugReportDialog = ref(false);
const bugReportText = computed(() => {
  const ignore = {
    [i18n.t("about.database-url")]: true,
    [i18n.t("about.default-group")]: true,
  };
  let text = "**Details**\n";
  appInfo.value?.forEach((item) => {
    if (ignore[item.name as string]) {
      return;
    }
    text += `${item.name as string}: ${item.value as string}\n`;
  });
  const ignoreChecks: {
    [key: string]: boolean;
  } = {
    "application-version": true,
  };
  text += "\n**Checks**\n";
  simpleChecks.value.forEach((item) => {
    if (ignoreChecks[item.id]) {
      return;
    }
    const status = item.status ? i18n.t("general.yes") : i18n.t("general.no");
    text += `${item.text.toString()}: ${status}\n`;
  });
  text += `${i18n.t("settings.email-configured")}: ${appConfig.value.emailReady ? i18n.t("general.yes") : i18n.t("general.no")}\n`;
  return text;
});
</script>

<style scoped>
.wrap-word {
  white-space: normal;
  word-wrap: break-word;
}
</style>
