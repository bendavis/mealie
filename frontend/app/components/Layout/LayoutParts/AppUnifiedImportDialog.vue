<template>
  <v-dialog
    :model-value="modelValue"
    max-width="560"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <v-card>
      <v-card-title class="d-flex align-center justify-space-between px-5 pt-4">
        <div class="d-flex align-center ga-2">
          <v-icon color="primary">
            {{ $miseIcons.plusBoxOutline }}
          </v-icon>
          <span class="font-weight-bold">Import or Create Recipe</span>
        </div>
        <v-btn
          icon
          size="small"
          variant="text"
          @click="$emit('update:modelValue', false)"
        >
          <v-icon>{{ $miseIcons.close }}</v-icon>
        </v-btn>
      </v-card-title>

      <v-tabs
        v-model="tab"
        color="primary"
        density="compact"
        class="px-4"
      >
        <v-tab value="url">
          URL Scrape
        </v-tab>
        <v-tab value="manual">
          Manual
        </v-tab>
        <v-tab value="more">
          AI Photo / Bulk / File
        </v-tab>
      </v-tabs>
      <v-divider />

      <v-card-text class="pa-5">
        <div v-if="tab === 'url'">
          <p class="text-body-2 text-medium-emphasis mb-4">
            Paste any recipe URL and Mealie will scrape ingredients, steps, nutrition, and photography.
          </p>
          <label class="mise-field-label">RECIPE URL</label>
          <v-text-field
            v-model.trim="importUrl"
            placeholder="https://example.com/recipe..."
            variant="outlined"
            density="comfortable"
            hide-details
            autofocus
            @keydown.enter.prevent="submitUrl()"
          />
          <v-alert
            v-if="errorMsg"
            type="error"
            variant="tonal"
            density="compact"
            class="mt-3"
          >
            {{ errorMsg }}
          </v-alert>
          <div class="d-flex justify-end mt-4">
            <v-btn
              color="primary"
              variant="flat"
              :loading="submitting"
              :disabled="!importUrl"
              :prepend-icon="$miseIcons.downloadOutline"
              @click="submitUrl()"
            >
              Import Recipe
            </v-btn>
          </div>
        </div>

        <div v-else-if="tab === 'manual'">
          <p class="text-body-2 text-medium-emphasis mb-4">
            Start a fresh recipe from scratch with a title.
          </p>
          <label class="mise-field-label">RECIPE NAME</label>
          <v-text-field
            v-model.trim="manualName"
            placeholder="e.g., Crispy Herb Skillet Chicken"
            variant="outlined"
            density="comfortable"
            hide-details
            @keydown.enter.prevent="submitManual"
          />
          <v-alert
            v-if="errorMsg"
            type="error"
            variant="tonal"
            density="compact"
            class="mt-3"
          >
            {{ errorMsg }}
          </v-alert>
          <div class="d-flex justify-end mt-4">
            <v-btn
              color="primary"
              variant="flat"
              :loading="submitting"
              :disabled="!manualName"
              :prepend-icon="$miseIcons.pencilPlusOutline"
              @click="submitManual"
            >
              Create & Edit
            </v-btn>
          </div>
        </div>

        <div
          v-else
          class="d-flex flex-column ga-2"
        >
          <v-btn
            variant="outlined"
            block
            class="justify-start"
            :prepend-icon="$miseIcons.cameraOutline"
            :to="`/g/${groupSlug}/r/create/image`"
            @click="$emit('update:modelValue', false)"
          >
            Scan Photo / Cookbook Page with AI
          </v-btn>
          <v-btn
            variant="outlined"
            block
            class="justify-start"
            :prepend-icon="$miseIcons.linkBoxVariantOutline"
            :to="`/g/${groupSlug}/r/create/url-bulk`"
            @click="$emit('update:modelValue', false)"
          >
            Bulk URL Import
          </v-btn>
          <v-btn
            variant="outlined"
            block
            class="justify-start"
            :prepend-icon="$miseIcons.codeJson"
            :to="`/g/${groupSlug}/r/create/html-or-json`"
            @click="$emit('update:modelValue', false)"
          >
            Import HTML / Schema.org JSON
          </v-btn>
          <v-btn
            variant="outlined"
            block
            class="justify-start"
            :prepend-icon="$miseIcons.folderZipOutline"
            to="/group/data/migrations"
            @click="$emit('update:modelValue', false)"
          >
            Zip / Migration Archive Import
          </v-btn>
        </div>
      </v-card-text>
    </v-card>
  </v-dialog>
  <RecipeImportDuplicateDialog
    :match="duplicate"
    :group-slug="groupSlug"
    @dismiss="dismiss"
    @continue="importAnyway"
    @open-existing="emit('update:modelValue', false)"
  />
</template>

<script setup lang="ts">
import RecipeImportDuplicateDialog from "~/components/Domain/Recipe/RecipeImportDuplicateDialog.vue";
import { useUserApi } from "~/composables/api";
import { useRecipeImportDuplicate } from "~/composables/use-recipe-import-duplicate";

interface Props {
  modelValue: boolean;
  groupSlug: string;
}

const props = defineProps<Props>();

const emit = defineEmits<{
  "update:modelValue": [val: boolean];
}>();

const auth = useMealieAuth();
const router = useRouter();
const api = useUserApi();
const { duplicate, catchDuplicate, dismiss, importAnyway } = useRecipeImportDuplicate();

const tab = ref<"url" | "manual" | "more">("url");
const importUrl = ref("");
const manualName = ref("");
const submitting = ref(false);
const errorMsg = ref("");

async function submitUrl(checkDuplicates = true, url = importUrl.value) {
  if (!url || submitting.value) return;
  submitting.value = true;
  errorMsg.value = "";
  try {
    const { data: slug, error } = await api.recipes.createOneByUrl(url, true, false, undefined, checkDuplicates);
    if (catchDuplicate(error, () => submitUrl(false, url))) return;
    if (!slug) throw error || new Error("Recipe creation failed");
    importUrl.value = "";
    emit("update:modelValue", false);
    if (slug) {
      router.push(`/g/${props.groupSlug}/r/${slug}`);
    }
  }
  catch (err: any) {
    errorMsg.value = err?.data?.detail || "Could not scrape that URL. Try HTML/JSON or Manual import.";
  }
  finally {
    submitting.value = false;
  }
}

async function submitManual() {
  if (!manualName.value || submitting.value) return;
  submitting.value = true;
  errorMsg.value = "";
  try {
    const slug = await $fetch<string>("/api/recipes", {
      method: "POST",
      body: { name: manualName.value },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    manualName.value = "";
    emit("update:modelValue", false);
    if (slug) {
      router.push(`/g/${props.groupSlug}/r/${slug}?edit=true`);
    }
  }
  catch (err: any) {
    errorMsg.value = err?.data?.detail || "Could not create recipe.";
  }
  finally {
    submitting.value = false;
  }
}
</script>

<style scoped>
.mise-field-label {
  display: block;
  font-family: var(--mise-mono);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--mise-text-muted);
  margin-bottom: 6px;
}
</style>
