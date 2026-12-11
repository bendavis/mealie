<template>
  <nav
    class="mise-mobile-nav d-print-none"
    aria-label="Mobile navigation"
  >
    <NuxtLink
      :to="`/g/${groupSlug}`"
      class="mise-mtab"
      :class="{ 'mise-mtab--active': isRecipesActive }"
    >
      <v-icon size="20">
        {{ $globals.icons.silverwareForkKnife }}
      </v-icon>
      <span>{{ $t("general.recipes") }}</span>
    </NuxtLink>

    <NuxtLink
      v-if="isOwnGroup"
      to="/household/mealplan/planner/view"
      class="mise-mtab"
      :class="{ 'mise-mtab--active': route.path.includes('/mealplan') }"
    >
      <v-icon size="20">
        {{ $globals.icons.calendarMultiselect }}
      </v-icon>
      <span>{{ $t("meal-plan.meal-planner") }}</span>
    </NuxtLink>

    <NuxtLink
      v-if="isOwnGroup"
      to="/shopping-lists"
      class="mise-mtab"
      :class="{ 'mise-mtab--active': route.path.startsWith('/shopping-lists') }"
    >
      <v-icon size="20">
        {{ $globals.icons.formatListCheck }}
      </v-icon>
      <span>{{ $t("shopping-list.shopping-lists") }}</span>
    </NuxtLink>

    <NuxtLink
      v-if="isOwnGroup"
      :to="`/g/${groupSlug}/cookbooks`"
      class="mise-mtab"
      :class="{ 'mise-mtab--active': route.path.includes('/cookbooks') }"
    >
      <v-icon size="20">
        {{ $globals.icons.book }}
      </v-icon>
      <span>{{ $t("cookbook.cookbooks") }}</span>
    </NuxtLink>

    <button
      type="button"
      class="mise-mtab"
      :class="{ 'mise-mtab--active': moreSheet }"
      @click="moreSheet = true"
    >
      <v-icon size="20">
        {{ $globals.icons.menu }}
      </v-icon>
      <span>More</span>
    </button>

    <!-- Mobile More Bottom Sheet (Pantry, Organizers, Timeline, Settings, Theme) -->
    <v-bottom-sheet v-model="moreSheet">
      <v-card class="pa-3 rounded-t-xl">
        <div class="d-flex align-center justify-space-between px-2 pb-2">
          <span class="mise-mono text-caption text-medium-emphasis">LIBRARY & SETTINGS</span>
          <v-btn
            icon
            size="small"
            variant="text"
            @click="moreSheet = false"
          >
            <v-icon>{{ $globals.icons.close }}</v-icon>
          </v-btn>
        </div>

        <v-list
          density="comfortable"
          nav
          @click="moreSheet = false"
        >
          <v-list-item
            v-if="isOwnGroup"
            :prepend-icon="$globals.icons.pantry"
            :title="$t('household.pantry')"
            to="/household/pantry"
          />
          <v-list-item
            v-if="isOwnGroup"
            :prepend-icon="$globals.icons.freezer"
            :title="$t('freezer.title')"
            to="/household/freezer"
          />
          <v-list-item
            v-if="isOwnGroup"
            :prepend-icon="$globals.icons.timelineText"
            :title="$t('recipe.timeline')"
            :to="`/g/${groupSlug}/recipes/timeline`"
          />
          <v-list-item
            v-if="isOwnGroup"
            :prepend-icon="$globals.icons.categories"
            :title="$t('sidebar.categories')"
            :to="`/g/${groupSlug}/recipes/categories`"
          />
          <v-list-item
            v-if="isOwnGroup"
            :prepend-icon="$globals.icons.tags"
            :title="$t('sidebar.tags')"
            :to="`/g/${groupSlug}/recipes/tags`"
          />
          <v-list-item
            v-if="isOwnGroup"
            :prepend-icon="$globals.icons.potSteam"
            :title="$t('tool.tools')"
            :to="`/g/${groupSlug}/recipes/tools`"
          />
          <v-divider class="my-2" />
          <v-list-item
            :prepend-icon="$vuetify.theme.current.dark ? $globals.icons.weatherSunny : $globals.icons.weatherNight"
            :title="$vuetify.theme.current.dark ? $t('settings.theme.light-mode') : $t('settings.theme.dark-mode')"
            @click.stop="toggleDark()"
          />
          <v-list-item
            v-if="loggedIn"
            :prepend-icon="$globals.icons.cog"
            :title="$t('profile.user-settings')"
            to="/user/profile"
          />
          <v-list-item
            v-if="canOrganize"
            :prepend-icon="$globals.icons.manageData"
            :title="$t('data-pages.data-management')"
            to="/group/data"
          />
          <v-list-item
            v-if="isAdmin"
            :prepend-icon="$globals.icons.wrench"
            :title="$t('settings.admin-settings')"
            to="/admin/site-settings"
          />
        </v-list>
      </v-card>
    </v-bottom-sheet>
  </nav>
</template>

<script setup lang="ts">
import { useLoggedInState } from "~/composables/use-logged-in-state";
import { useToggleDarkMode } from "~/composables/use-utils";

const props = defineProps<{
  groupSlug: string;
}>();

const route = useRoute();
const { $globals } = useNuxtApp();
const { loggedIn, isOwnGroup } = useLoggedInState();
const toggleDark = useToggleDarkMode();
const auth = useMealieAuth();

const moreSheet = ref(false);
const isAdmin = computed(() => auth.user.value?.admin ?? false);
const canOrganize = computed(() => auth.user.value?.canOrganize ?? false);

const isRecipesActive = computed(() => {
  return route.path === `/g/${props.groupSlug}`
    || route.path === `/g/${props.groupSlug}/`
    || route.path.includes(`/g/${props.groupSlug}/r/`);
});
</script>

<style scoped lang="scss">
.mise-mobile-nav {
  display: none;
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  height: 60px;
  background: var(--mise-surface);
  border-top: 1px solid var(--mise-border);
  z-index: 1015;
  grid-template-columns: repeat(5, 1fr);
}

.mise-mtab {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  font-size: 10.5px;
  font-weight: 500;
  color: var(--mise-text-muted);
  text-decoration: none;
  border: none;
  background: transparent;
  cursor: pointer;
  min-width: 0;

  span {
    max-width: 68px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  &--active {
    color: var(--mise-primary);
    font-weight: 600;
  }
}

@media (max-width: 780px) {
  .mise-mobile-nav {
    display: grid;
  }
}
</style>
