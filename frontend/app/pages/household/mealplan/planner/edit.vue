<template>
  <div />
</template>

<script setup lang="ts">
// The planner has one page now, where meals are added, moved, and changed in place; older links still open it
const route = useRoute();
await navigateTo({ path: "/household/mealplan/planner/view", query: route.query }, { replace: true });
</script>
