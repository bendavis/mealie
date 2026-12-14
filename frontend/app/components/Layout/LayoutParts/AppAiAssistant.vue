<template>
  <v-navigation-drawer
    :model-value="modelValue"
    location="right"
    temporary
    :width="$vuetify.display.smAndDown ? 340 : 400"
    class="mise-ai-drawer"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div class="mise-ai-shell">
      <header class="mise-ai-head">
        <div class="d-flex align-center ga-2">
          <v-icon
            color="primary"
            size="18"
          >
            {{ $miseIcons.sparkles }}
          </v-icon>
          <span class="font-weight-bold text-body-1">Kitchen Assistant</span>
        </div>
        <div class="d-flex align-center ga-1">
          <v-btn
            size="small"
            variant="text"
            :disabled="busy || sending || resetting"
            :loading="resetting"
            @click="resetChat"
          >
            {{ $t("settings.ask-ai.new-chat") }}
          </v-btn>
          <v-btn
            icon
            size="x-small"
            variant="text"
            aria-label="Close Kitchen Assistant"
            @click="$emit('update:modelValue', false)"
          >
            <v-icon size="18">
              {{ $miseIcons.close }}
            </v-icon>
          </v-btn>
        </div>
      </header>

      <!-- Auto Screen Context Pill -->
      <div class="mise-ai-context">
        <span class="mise-ai-ctx-dot" />
        <span class="text-truncate">On screen: {{ screenContextLabel }}</span>
      </div>

      <!-- Messages -->
      <div
        ref="messagesEl"
        class="mise-ai-messages"
      >
        <div
          v-if="messages.length === 0"
          class="mise-ai-welcome"
        >
          <div class="font-weight-semibold mb-2">
            How can I help in the kitchen?
          </div>
          <div class="d-flex flex-column ga-2">
            <button
              v-for="prompt in starterPrompts"
              :key="prompt"
              type="button"
              class="mise-ai-starter"
              :disabled="sending || busy || resetting || !!draftImages.length"
              @click="sendMessage(prompt)"
            >
              {{ prompt }}
            </button>
          </div>
        </div>

        <div
          v-for="(msg, i) in visibleMessages"
          :key="i === messages.length ? 'active' : i"
          class="mise-ai-msg"
          :class="msg.role === 'user' ? 'mise-ai-msg--user' : 'mise-ai-msg--assistant'"
          :aria-live="i === messages.length ? 'polite' : undefined"
        >
          <ul
            v-if="msg.toolCalls.length"
            class="mise-ai-tools"
            role="list"
            :aria-label="$t('settings.ask-ai.tool-activity')"
          >
            <li v-for="tool in msg.toolCalls" :key="tool.id" class="mise-ai-tool">
              <span>{{ tool.title || $t("settings.ask-ai.unnamed-tool") }}</span>
              <span class="text-caption text-medium-emphasis">
                {{ $t(`settings.ask-ai.tool-status.${tool.status}`) }}
              </span>
            </li>
          </ul>
          <div v-if="msg.role === 'user'">
            <div v-if="msg.text">
              {{ msg.text }}
            </div>
            <ul v-if="msg.attachments.length" class="mise-ai-attachments" role="list" :aria-label="$t('settings.ask-ai.attached-photos')">
              <li v-for="(name, index) in msg.attachments" :key="index">
                <v-icon :icon="mdiPaperclip" size="14" />
                {{ name }}
              </li>
            </ul>
          </div>
          <SafeMarkdown v-else-if="msg.text" :source="msg.text" class="mise-ai-markdown" />
          <span v-else-if="!msg.toolCalls.length" class="text-caption text-medium-emphasis">
            {{ $t("settings.ask-ai.thinking") }}
          </span>
        </div>
      </div>

      <v-alert v-if="chatError" type="error" density="compact" class="mx-3 my-2" role="alert">
        {{ chatError }}
      </v-alert>
      <v-alert v-if="permission" type="info" density="compact" class="mx-3 my-2" role="status">
        {{ $t(permission.kind === "mcp" ? "settings.ask-ai.permission-mcp-reply" : "settings.ask-ai.permission-web-search-reply",
              [permission.title]) }}
        <div class="d-flex ga-2 mt-2">
          <v-btn size="small" :disabled="answering" @click="answerPermission(true)">
            {{ $t("settings.ask-ai.allow") }}
          </v-btn>
          <v-btn size="small" variant="text" :disabled="answering" @click="answerPermission(false)">
            {{ $t("settings.ask-ai.deny") }}
          </v-btn>
        </div>
      </v-alert>

      <!-- Composer -->
      <ul v-if="draftImages.length" class="mise-ai-previews" role="list" :aria-label="$t('settings.ask-ai.photos-to-send')">
        <li v-for="image in draftImages" :key="image.url" class="mise-ai-preview">
          <img v-if="image.preview" :src="image.url" alt="" @error="image.preview = false">
          <v-icon v-else :icon="mdiImageOutline" size="24" />
          <span :title="image.file.name" class="text-truncate">{{ image.file.name }}</span>
          <v-btn
            :icon="mdiClose"
            :aria-label="$t('settings.ask-ai.remove-photo', [image.file.name])"
            :disabled="sending || resetting"
            size="x-small"
            variant="text"
            @click="removeImage(image)"
          />
        </li>
      </ul>
      <p v-if="draftImages.length && !supportsImages" role="status" class="mx-3 mb-2 text-caption">
        {{ $t("settings.ask-ai.photos-unavailable") }}
      </p>
      <form
        class="mise-ai-composer"
        @paste="pasteImages"
        @submit.prevent="sendMessage(draft, draftImages)"
      >
        <input
          v-model="draft"
          type="text"
          class="mise-ai-input"
          placeholder="Ask about recipes, pantry, or meal plan..."
          :disabled="sending || busy || resetting"
        >
        <template v-if="supportsImages">
          <input
            ref="imageInput"
            type="file"
            :accept="imageAccept"
            multiple
            hidden
            @change="pickImages"
          >
          <v-btn
            :icon="mdiPaperclip"
            size="small"
            variant="text"
            type="button"
            :aria-label="$t('settings.ask-ai.attach-photos')"
            :title="$t('settings.ask-ai.attach-photos')"
            :disabled="sending || busy || resetting"
            @click="imageInput?.click()"
          />
        </template>
        <v-btn
          v-if="speechSupported"
          icon
          size="small"
          :color="listening ? 'primary' : undefined"
          variant="text"
          aria-label="Voice input"
          @click="toggleVoice"
        >
          <v-icon size="18">
            {{ listening ? $miseIcons.microphone : $miseIcons.microphoneOutline }}
          </v-icon>
        </v-btn>
        <v-btn
          icon
          size="small"
          color="primary"
          variant="flat"
          type="submit"
          :disabled="!canSend"
          aria-label="Send message"
        >
          <v-icon size="16">
            {{ $miseIcons.arrowUp }}
          </v-icon>
        </v-btn>
      </form>
    </div>
  </v-navigation-drawer>
</template>

<script setup lang="ts">
import { mdiClose, mdiImageOutline, mdiPaperclip } from "@mdi/js";
import { useIntervalFn } from "@vueuse/core";
import SafeMarkdown from "~/components/global/SafeMarkdown.vue";
import type { AiChatMessage, AiChatPermission, AiChatToolCall, AskAiProvider } from "~/lib/api/types/ai";
import { useMiseAiApi } from "~/lib/api/user/mise-ai";

interface Props {
  modelValue: boolean;
}

const props = defineProps<Props>();

const emit = defineEmits<{
  "update:modelValue": [val: boolean];
}>();

const route = useRoute();
const aiApi = useMiseAiApi();
const i18n = useI18n();

interface DraftImage {
  file: File;
  url: string;
  preview: boolean;
}

const MAX_IMAGES = 3;
const MAX_IMAGE_BYTES = 12 * 1024 ** 2;
const imageTypes = ["image/jpeg", "image/png", "image/webp", "image/heic", "image/heif", "image/gif"];
const imageAccept = [...imageTypes, ".heic", ".heif"].join(",");

const draft = ref("");
const imageInput = ref<HTMLInputElement | null>(null);
const draftImages = ref<DraftImage[]>([]);
const supportsImages = ref(false);
const sending = ref(false);
const listening = ref(false);
const messagesEl = ref<HTMLElement | null>(null);
const messages = ref<AiChatMessage[]>([]);
const activeToolCalls = ref<AiChatToolCall[]>([]);
const provider = ref<AskAiProvider>("api");
const permission = ref<AiChatPermission | null>(null);
const busy = ref(false);
const resetting = ref(false);
const answering = ref(false);
const chatError = ref("");
let stateRequest = 0;
let answeredPermission: string | undefined;

const canSend = computed(() => !sending.value && !busy.value && !resetting.value
  && (draftImages.value.length ? supportsImages.value : !!draft.value.trim()));

const visibleMessages = computed<AiChatMessage[]>(() => {
  if (!sending.value && !busy.value) return messages.value;
  return [...messages.value, { role: "assistant", text: "", toolCalls: activeToolCalls.value, attachments: [] }];
});

async function refreshChat() {
  const request = ++stateRequest;
  try {
    const state = await aiApi.chatState();
    if (request !== stateRequest || resetting.value) return;
    const messageCount = messages.value.length;
    const toolCount = activeToolCalls.value.length;
    busy.value = state.busy;
    supportsImages.value = state.supportsImages;
    permission.value = state.permission?.id === answeredPermission ? null : state.permission;
    activeToolCalls.value = state.activeToolCalls;
    if (!sending.value && (state.provider !== "api" || provider.value !== state.provider)) {
      messages.value = state.messages;
    }
    provider.value = state.provider;
    if (messageCount !== messages.value.length || toolCount !== activeToolCalls.value.length) {
      await nextTick();
      scrollToBottom();
    }
  }
  catch {
    // A later poll or chat request can recover after the connection returns.
  }
}

const { pause: pauseChatPoll, resume: resumeChatPoll } = useIntervalFn(
  () => refreshChat(), 1500, { immediate: false },
);

watch(() => props.modelValue, (open) => {
  if (open) {
    void refreshChat();
    resumeChatPoll();
  }
  else {
    pauseChatPoll();
  }
});

async function resetChat() {
  if (busy.value || sending.value || resetting.value) return;
  resetting.value = true;
  chatError.value = "";
  try {
    ++stateRequest;
    await aiApi.resetChat();
    messages.value = [];
    activeToolCalls.value = [];
    draft.value = "";
    clearDraftImages();
    permission.value = null;
  }
  catch {
    chatError.value = i18n.t("settings.ask-ai.reset-error");
  }
  finally {
    resetting.value = false;
  }
}

async function answerPermission(allow: boolean) {
  if (!permission.value || answering.value) return;
  const id = permission.value.id;
  answering.value = true;
  chatError.value = "";
  try {
    await aiApi.answerChatPermission(id, allow);
    answeredPermission = id;
    if (permission.value?.id === id) permission.value = null;
  }
  catch {
    chatError.value = i18n.t("settings.ask-ai.permission-error");
    await refreshChat();
  }
  finally {
    answering.value = false;
  }
}

const speechSupported = computed(() => {
  if (typeof window === "undefined") return false;
  return "SpeechRecognition" in window || "webkitSpeechRecognition" in window;
});

const screenContext = computed(() => {
  const isRecipeRoute = route.path.includes("/r/") && !route.path.includes("/r/create");
  const recipeSlug = isRecipeRoute && typeof route.params.slug === "string" ? route.params.slug : undefined;
  const shoppingListId = typeof route.params.id === "string" && route.path.includes("shopping") ? route.params.id : undefined;
  let view = "recipes";
  if (recipeSlug) view = "recipe";
  else if (route.path.includes("mealplan")) view = "mealplan";
  else if (route.path.includes("shopping")) view = "shopping";
  else if (route.path.includes("pantry")) view = "pantry";
  else if (route.path.includes("/household/freezer")) view = "freezer";
  else if (route.path.includes("timeline")) view = "timeline";
  return {
    view,
    recipeSlug,
    shoppingListId,
  };
});

const screenContextLabel = computed(() => {
  if (screenContext.value.recipeSlug) {
    const pretty = screenContext.value.recipeSlug
      .split("-")
      .map(w => w.charAt(0).toUpperCase() + w.slice(1))
      .join(" ");
    return `Recipe · ${pretty}`;
  }
  if (route.path.includes("mealplan")) return "Meal Planner";
  if (route.path.includes("shopping")) return "Shopping Lists";
  if (route.path.includes("pantry")) return "Pantry";
  if (screenContext.value.view === "freezer") return i18n.t("freezer.title");
  if (route.path.includes("timeline")) return "Cooking Timeline";
  return "Recipes";
});

const starterPrompts = computed(() => {
  if (screenContext.value.view === "freezer") {
    return [
      i18n.t("settings.ask-ai.freezer-stock-prompt"),
      i18n.t("settings.ask-ai.freezer-thaw-prompt"),
    ];
  }
  return [
    "What can I cook tonight with my pantry?",
    "Smart fill my open dinners this week",
    "Estimate grocery cost for this recipe",
    "What ingredients am I running low on?",
  ];
});

function pickImages(event: Event) {
  const input = event.target as HTMLInputElement;
  addImages(Array.from(input.files ?? []));
  input.value = "";
}

function pasteImages(event: ClipboardEvent) {
  if (!supportsImages.value || sending.value || busy.value || resetting.value) return;
  const images = Array.from(event.clipboardData?.files ?? []).filter(file => file.type.startsWith("image/"));
  if (!images.length) return;
  event.preventDefault();
  addImages(images);
}

function addImages(files: File[]) {
  if (!supportsImages.value || sending.value || busy.value || resetting.value) return;
  chatError.value = "";
  for (const file of files) {
    if (draftImages.value.length === MAX_IMAGES) {
      chatError.value = i18n.t("settings.ask-ai.photo-count", [MAX_IMAGES]);
      break;
    }
    if (!imageTypes.includes(file.type) && !/\.(jpe?g|png|webp|hei[cf]|gif)$/i.test(file.name)) {
      chatError.value = i18n.t("settings.ask-ai.photo-format");
      continue;
    }
    if (file.size > MAX_IMAGE_BYTES) {
      chatError.value = i18n.t("settings.ask-ai.photo-size");
      continue;
    }
    draftImages.value.push({ file, url: URL.createObjectURL(file), preview: true });
  }
}

function removeImage(image: DraftImage) {
  URL.revokeObjectURL(image.url);
  draftImages.value = draftImages.value.filter(candidate => candidate.url !== image.url);
}

function clearDraftImages() {
  for (const image of draftImages.value) URL.revokeObjectURL(image.url);
  draftImages.value = [];
}

async function sendMessage(text: string, images: DraftImage[] = []) {
  const clean = text.trim();
  if (sending.value || busy.value || resetting.value || (images.length ? !supportsImages.value : !clean)) return;
  chatError.value = "";
  messages.value.push({ role: "user", text: clean, toolCalls: [], attachments: images.map(image => image.file.name) });
  draft.value = "";
  sending.value = true;
  await nextTick();
  scrollToBottom();

  try {
    const res = await aiApi.chat(clean, screenContext.value, images.map(image => image.file));
    messages.value.push({ role: "assistant", text: res.reply, toolCalls: res.toolCalls, attachments: [] });
    if (images.length) clearDraftImages();
    busy.value = false;
    activeToolCalls.value = [];
  }
  catch (error) {
    messages.value.pop();
    const detail = (error as { data?: { detail?: unknown } }).data?.detail;
    chatError.value = typeof detail === "string" ? detail : i18n.t("settings.ask-ai.chat-error");
    draft.value = clean;
  }
  finally {
    sending.value = false;
    await refreshChat();
    await nextTick();
    scrollToBottom();
  }
}

function scrollToBottom() {
  if (messagesEl.value) {
    messagesEl.value.scrollTop = messagesEl.value.scrollHeight;
  }
}

function toggleVoice() {
  if (!speechSupported.value) return;
  const SR = (window as any).SpeechRecognition || (window as any).webkitSpeechRecognition;
  if (!SR) return;
  const recognition = new SR();
  recognition.lang = "en-US";
  recognition.interimResults = false;
  listening.value = true;
  recognition.onresult = (event: any) => {
    const transcript = event.results?.[0]?.[0]?.transcript;
    if (transcript) {
      draft.value = transcript;
    }
    listening.value = false;
  };
  recognition.onerror = () => {
    listening.value = false;
  };
  recognition.onend = () => {
    listening.value = false;
  };
  recognition.start();
}

function onKeydown(e: KeyboardEvent) {
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "j") {
    e.preventDefault();
    emit("update:modelValue", true);
  }
}

onMounted(() => window.addEventListener("keydown", onKeydown));
onUnmounted(() => {
  window.removeEventListener("keydown", onKeydown);
  clearDraftImages();
});
</script>

<style scoped>
.mise-ai-drawer {
  z-index: 2005 !important;
}

.mise-ai-shell {
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--mise-surface, #ffffff);
}

.mise-ai-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
}

.mise-ai-context {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 16px;
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  color: var(--mise-text-muted, #64748b);
  background: var(--mise-surface-2, #f8fafc);
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
}

.mise-ai-ctx-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--mise-accent, #e85d04);
  flex-shrink: 0;
}

.mise-ai-messages {
  flex: 1;
  overflow-y: auto;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.mise-ai-starter {
  text-align: left;
  padding: 9px 12px;
  border-radius: 8px;
  font-size: 13px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.12));
  background: var(--mise-surface-2, #f8fafc);
  cursor: pointer;
}

.mise-ai-starter:hover {
  border-color: var(--mise-accent, #e85d04);
}

.mise-ai-msg {
  max-width: 95%;
  padding: 10px 12px;
  border-radius: 10px;
  font-size: 13.5px;
  line-height: 1.45;
  overflow-wrap: anywhere;
}

.mise-ai-msg--user {
  align-self: flex-end;
  max-width: 88%;
  background: var(--mise-accent, #e85d04);
  color: #ffffff;
  white-space: pre-wrap;
}

.mise-ai-msg--assistant {
  align-self: flex-start;
  background: var(--mise-surface-2, #f1f5f9);
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
}

.mise-ai-attachments {
  list-style: none;
  padding: 0;
}

.mise-ai-attachments li {
  display: flex;
  align-items: center;
  gap: 6px;
}

.mise-ai-previews {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  list-style: none;
  padding: 0 12px 8px;
}

.mise-ai-preview {
  display: flex;
  align-items: center;
  min-width: 0;
  max-width: 100%;
  gap: 6px;
  padding: 4px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.12));
  border-radius: 8px;
  font-size: 12px;
}

.mise-ai-preview img {
  width: 38px;
  height: 38px;
  object-fit: cover;
  border-radius: 4px;
}

.mise-ai-tools {
  display: grid;
  gap: 4px;
  padding: 0;
  list-style: none;
}

.mise-ai-tool {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  padding: 4px 8px;
  border-radius: 6px;
  background: var(--mise-surface, #ffffff);
}

.mise-ai-tool .text-caption {
  flex-shrink: 0;
}

.mise-ai-markdown {
  overflow-x: auto;
}

.mise-ai-tools + .mise-ai-markdown {
  margin-top: 8px;
}

.mise-ai-markdown :deep(h1),
.mise-ai-markdown :deep(h2) {
  font-size: 1.2em;
}

.mise-ai-markdown :deep(h3),
.mise-ai-markdown :deep(h4),
.mise-ai-markdown :deep(h5),
.mise-ai-markdown :deep(h6) {
  font-size: 1.05em;
}

.mise-ai-markdown :deep(pre) {
  overflow-x: auto;
  padding: 8px;
  border-radius: 6px;
  background: var(--mise-surface, #ffffff);
}

.mise-ai-markdown :deep(img) {
  max-width: 100%;
  height: auto;
}

.mise-ai-markdown :deep(a) {
  text-decoration: underline;
}

.mise-ai-composer {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 12px;
  border-top: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
}

.mise-ai-input {
  flex: 1;
  min-width: 0;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.14));
  border-radius: 8px;
  padding: 8px 10px;
  font-size: 13px;
  background: var(--mise-surface-2, #f8fafc);
  color: inherit;
  outline: none;
}

.mise-ai-input:focus {
  border-color: var(--mise-accent, #e85d04);
}
</style>
