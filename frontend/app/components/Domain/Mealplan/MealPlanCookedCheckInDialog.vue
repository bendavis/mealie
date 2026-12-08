<template>
  <v-dialog
    :model-value="modelValue"
    max-width="440"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <v-card>
      <v-card-title class="d-flex align-center justify-space-between px-5 pt-4">
        <div class="d-flex align-center ga-2">
          <v-icon color="success">
            {{ $miseIcons.checkCircleOutline }}
          </v-icon>
          <span class="font-weight-bold">Quick Cook Check-In</span>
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

      <v-card-text class="px-5 pb-4">
        <p class="text-body-2 text-medium-emphasis mb-3">
          How did <strong>{{ recipeName }}</strong> turn out? (Optional — takes 10 seconds)
        </p>

        <div class="mb-3">
          <div class="mise-checkin-label mb-1">
            RATING
          </div>
          <div class="d-flex ga-1">
            <v-btn
              v-for="star in 5"
              :key="star"
              icon
              size="small"
              variant="text"
              :color="rating >= star ? 'primary' : undefined"
              @click="rating = star"
            >
              <v-icon>{{ rating >= star ? $miseIcons.star : $miseIcons.starOutline }}</v-icon>
            </v-btn>
          </div>
        </div>

        <v-textarea
          v-model="note"
          label="Cook note (optional)"
          placeholder="e.g., Added extra garlic, crisped skin 2 min longer"
          variant="outlined"
          density="compact"
          rows="2"
          hide-details
        />
      </v-card-text>

      <v-card-actions class="px-5 pb-4">
        <v-btn
          variant="text"
          size="small"
          @click="submit(true)"
        >
          Just Mark Cooked
        </v-btn>
        <v-spacer />
        <v-btn
          color="primary"
          variant="flat"
          size="small"
          :loading="saving"
          @click="submit(false)"
        >
          Save & Log
        </v-btn>
      </v-card-actions>
    </v-card>
  </v-dialog>
</template>

<script setup lang="ts">
interface Props {
  modelValue: boolean;
  recipeName: string;
  saving?: boolean;
}

defineProps<Props>();

const emit = defineEmits<{
  "update:modelValue": [val: boolean];
  "confirm": [payload: { rating: number | null; note: string | null }];
}>();

const rating = ref(0);
const note = ref("");

function submit(skipDetails: boolean) {
  emit("confirm", {
    rating: skipDetails || rating.value === 0 ? null : rating.value,
    note: skipDetails || !note.value.trim() ? null : note.value.trim(),
  });
  rating.value = 0;
  note.value = "";
}
</script>

<style scoped>
.mise-checkin-label {
  font-family: var(--mise-mono);
  font-size: 10.5px;
  font-weight: 700;
  color: var(--mise-text-faint);
}
</style>
