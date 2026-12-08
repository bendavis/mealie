<template>
  <v-dialog :model-value="!!match" max-width="440" @update:model-value="updateOpen">
    <v-card v-if="match" :title="$t('jev.duplicate-title')">
      <v-card-text>{{ $t("jev.duplicate-description", { recipe: match.recipeName }) }}</v-card-text>
      <v-card-actions class="flex-wrap ga-2">
        <v-btn variant="text" @click="$emit('dismiss')">
          {{ $t("general.cancel") }}
        </v-btn>
        <v-btn :to="`/g/${groupSlug}/r/${match.slug}`" variant="tonal" @click="openExisting">
          {{ $t("jev.open-existing") }}
        </v-btn>
        <v-btn color="primary" variant="flat" @click="$emit('continue')">
          {{ $t("jev.import-anyway") }}
        </v-btn>
      </v-card-actions>
    </v-card>
  </v-dialog>
</template>

<script setup lang="ts">
import type { RecipeImportDuplicateError } from "~/composables/use-recipe-import-duplicate";

defineProps<{ match?: RecipeImportDuplicateError; groupSlug: string }>();
const emit = defineEmits<{ dismiss: []; continue: []; openExisting: [] }>();

function updateOpen(value: boolean) {
  if (!value) emit("dismiss");
}

function openExisting() {
  emit("dismiss");
  emit("openExisting");
}
</script>
