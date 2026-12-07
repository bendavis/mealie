<template>
  <div
    class="mise-recipe-placeholder"
    :class="{ 'mise-recipe-placeholder--compact': compact }"
    :style="containerStyle"
  >
    <svg
      class="mise-recipe-placeholder__svg"
      viewBox="0 0 80 80"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
    >
      <!-- Cloche handle -->
      <circle
        cx="40"
        cy="20"
        r="3.5"
        stroke="currentColor"
        stroke-width="2"
      />
      <!-- Cloche dome -->
      <path
        d="M16 52C16 38.7452 26.7452 28 40 28C53.2548 28 64 38.7452 64 52"
        stroke="currentColor"
        stroke-width="2"
        stroke-linecap="round"
      />
      <!-- Subtle highlight arc -->
      <path
        d="M25 46C26.5 39.5 31.5 35 38 34"
        stroke="currentColor"
        stroke-width="1.5"
        stroke-linecap="round"
        opacity="0.45"
      />
      <!-- Platter base -->
      <line
        x1="10"
        y1="52"
        x2="70"
        y2="52"
        stroke="currentColor"
        stroke-width="2"
        stroke-linecap="round"
      />
      <line
        x1="22"
        y1="58"
        x2="58"
        y2="58"
        stroke="currentColor"
        stroke-width="1.75"
        stroke-linecap="round"
        opacity="0.55"
      />
    </svg>
    <span
      v-if="!compact && label"
      class="mise-recipe-placeholder__label"
    >
      {{ label }}
    </span>
    <slot />
  </div>
</template>

<script setup lang="ts">
interface Props {
  height?: number | string;
  minHeight?: number | string;
  compact?: boolean;
  label?: string;
}

const props = withDefaults(defineProps<Props>(), {
  height: "100%",
  minHeight: 125,
  compact: false,
  label: "",
});

const containerStyle = computed(() => ({
  height: typeof props.height === "number" ? `${props.height}px` : props.height,
  minHeight: typeof props.minHeight === "number" ? `${props.minHeight}px` : props.minHeight,
}));
</script>

<style scoped>
.mise-recipe-placeholder {
  position: relative;
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  color: var(--mise-text-muted, #64748b);
  background-color: var(--mise-surface-2, #f1f5f9);
  background-image: radial-gradient(var(--mise-border, rgba(15, 23, 42, 0.1)) 1px, transparent 1px);
  background-size: 14px 14px;
  overflow: hidden;
  user-select: none;
}

.mise-recipe-placeholder__svg {
  width: 52px;
  height: 52px;
  opacity: 0.7;
}

.mise-recipe-placeholder--compact .mise-recipe-placeholder__svg {
  width: 22px;
  height: 22px;
}

.mise-recipe-placeholder__label {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  opacity: 0.7;
}
</style>
