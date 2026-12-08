<template>
  <v-app-bar
    clipped-left
    height="52"
    app
    flat
    class="mise-topbar d-print-none"
  >
    <div class="mise-topbar-inner">
      <div class="mise-topbar-left">
        <slot />
        <RouterLink
          :to="routerLink"
          class="mise-brand"
        >
          <v-img
            v-if="$appInfo.brandingLogoUrl"
            :src="$appInfo.brandingLogoUrl"
            width="28"
            height="28"
            class="rounded"
          />
          <span
            v-else
            class="mise-brand-mark mise-mono"
          >
            M/
          </span>
          <span class="mise-brand-name d-none d-sm-inline">
            {{ $appInfo.brandingName }}
          </span>
        </RouterLink>

        <RecipeDialogSearch ref="domSearchDialog" />

        <button
          v-if="menu"
          type="button"
          class="mise-cmd-trigger"
          @click="activateSearch"
        >
          <v-icon
            size="16"
            class="mise-cmd-icon"
          >
            {{ $globals.icons.search }}
          </v-icon>
          <span class="mise-cmd-placeholder">
            {{ $t("search.search-hint") }}
          </span>
          <kbd class="mise-kbd mise-mono d-none d-md-inline-flex">⌘K</kbd>
        </button>
      </div>

      <div
        v-if="menu"
        class="mise-topbar-right"
      >
        <v-btn
          icon
          size="small"
          variant="text"
          class="d-none d-sm-inline-flex"
          :title="$vuetify.theme.current.dark ? $t('settings.theme.light-mode') : $t('settings.theme.dark-mode')"
          @click="toggleDark()"
        >
          <v-icon size="18">
            {{ $vuetify.theme.current.dark ? $globals.icons.weatherSunny : $globals.icons.weatherNight }}
          </v-icon>
        </v-btn>

        <slot name="actions" />

        <v-btn
          v-if="loggedIn"
          variant="text"
          size="small"
          class="d-none d-md-inline-flex"
          @click="logout()"
        >
          <v-icon
            start
            size="17"
          >
            {{ $globals.icons.logout }}
          </v-icon>
          {{ $t("user.logout") }}
        </v-btn>
        <v-btn
          v-else
          variant="flat"
          color="primary"
          size="small"
          nuxt
          to="/login"
        >
          <v-icon
            start
            size="17"
          >
            {{ $globals.icons.user }}
          </v-icon>
          {{ $t("user.login") }}
        </v-btn>
      </div>
    </div>
  </v-app-bar>
</template>

<script setup lang="ts">
import { useLoggedInState } from "~/composables/use-logged-in-state";
import { useToggleDarkMode } from "~/composables/use-utils";
import type RecipeDialogSearch from "~/components/Domain/Recipe/RecipeDialogSearch.vue";

defineProps({
  menu: {
    type: Boolean,
    default: true,
  },
});

const auth = useMealieAuth();
const { loggedIn } = useLoggedInState();
const toggleDark = useToggleDarkMode();
const route = useRoute();
const groupSlug = computed(() => route.params.groupSlug as string || auth.user.value?.groupSlug || "");

const routerLink = computed(() => groupSlug.value ? `/g/${groupSlug.value}` : "/");
const domSearchDialog = ref<InstanceType<typeof RecipeDialogSearch> | null>(null);

const emit = defineEmits<{
  "open-command-palette": [];
}>();

function activateSearch() {
  emit("open-command-palette");
}

function handleKeyEvent(e: KeyboardEvent) {
  const activeTag = document.activeElement?.tagName;
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
    e.preventDefault();
    activateSearch();
    return;
  }
  if (e.key === "/" && activeTag !== "INPUT" && activeTag !== "TEXTAREA") {
    e.preventDefault();
    activateSearch();
  }
}

onMounted(() => {
  document.addEventListener("keydown", handleKeyEvent);
});

onBeforeUnmount(() => {
  document.removeEventListener("keydown", handleKeyEvent);
});

async function logout() {
  try {
    await auth.signOut("/login?direct=1");
  }
  catch (e) {
    console.error(e);
  }
}
</script>

<style scoped lang="scss">
.v-toolbar {
  z-index: 2010 !important;
}

.mise-topbar-inner {
  width: 100%;
  height: 100%;
  padding: 0 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  min-width: 0;
}

.mise-topbar-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1;
  min-width: 0;
}

.mise-topbar-right {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}

.mise-brand {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  text-decoration: none;
  color: var(--mise-text);
  flex-shrink: 0;
}

.mise-brand-mark {
  width: 28px;
  height: 28px;
  border-radius: 7px;
  background: var(--mise-text);
  color: var(--mise-bg);
  font-weight: 700;
  font-size: 12px;
  display: inline-grid;
  place-items: center;
}

.mise-brand-name {
  font-weight: 700;
  font-size: 15px;
  letter-spacing: -0.02em;
}

.mise-cmd-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  padding: 0 11px;
  border-radius: 8px;
  border: 1px solid var(--mise-border);
  background: var(--mise-bg);
  color: var(--mise-text-faint);
  font-size: 13px;
  width: 300px;
  max-width: 100%;
  min-width: 0;
  cursor: pointer;
  transition:
    border-color 0.15s ease,
    color 0.15s ease;

  &:hover {
    border-color: var(--mise-border-strong);
    color: var(--mise-text-muted);
  }
}

.mise-cmd-placeholder {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.mise-kbd {
  margin-left: auto;
  font-size: 10.5px;
  padding: 2px 6px;
  border-radius: 5px;
  background: var(--mise-surface);
  border: 1px solid var(--mise-border);
  color: var(--mise-text-faint);
}

@media (max-width: 780px) {
  .mise-cmd-trigger {
    width: auto;
    flex: 1;
  }
}
</style>
