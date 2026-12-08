<template>
  <div>
    <div
      v-if="groupName"
      class="mise-page-head px-3 pt-4"
    >
      <div>
        <div class="mise-page-eyebrow">
          KITCHEN · COOKING LOG
        </div>
        <h1 class="mise-page-title">
          {{ $t("recipe.group-global-timeline", { groupName }) }}
        </h1>
      </div>
    </div>
    <v-sheet
      :class="$vuetify.display.smAndDown ? 'pa-2' : 'px-3 py-0'"
      style="background-color: transparent;"
    >
      <RecipeTimelineStats />
      <RecipeTimeline
        v-if="queryFilter"
        v-model="ready"
        show-recipe-cards
        :query-filter="queryFilter"
      />
    </v-sheet>
  </div>
</template>

<script setup lang="ts">
import { useUserApi } from "~/composables/api";
import RecipeTimeline from "~/components/Domain/Recipe/RecipeTimeline.vue";
import RecipeTimelineStats from "~/components/Domain/Recipe/RecipeTimelineStats.vue";

definePageMeta({
  middleware: ["auth", "group-only"],
});

const i18n = useI18n();
const api = useUserApi();
const ready = ref<boolean>(false);

useSeoMeta({
  title: i18n.t("recipe.timeline"),
});

const groupName = ref<string>("");
const queryFilter = ref<string>("");
async function fetchHousehold() {
  const { data } = await api.households.getCurrentUserHousehold();
  if (data) {
    queryFilter.value = `recipe.group_id="${data.groupId}"`;
    groupName.value = data.group;
  }

  ready.value = true;
}

useAsyncData("house-hold", fetchHousehold);
</script>
