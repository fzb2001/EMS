<template>
  <div class="search-panel">
    <el-form :inline="true" :model="model" class="search-panel__form" @submit.prevent>
      <slot />
      <div v-if="$slots.actions" class="search-panel__actions">
        <slot name="actions" />
      </div>
    </el-form>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  model: Record<string, unknown>
}>()
</script>

<style scoped>
.search-panel {
  margin-bottom: var(--ems-space-4);
  padding: var(--ems-space-4);
  background-color: var(--ems-surface);
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-md);
  box-shadow: var(--ems-shadow-card);
}

.search-panel__form {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  row-gap: var(--ems-space-2);
}

.search-panel__form :deep(.el-form-item) {
  margin-right: var(--ems-space-4);
  margin-bottom: 0;
}

.search-panel__actions {
  display: flex;
  align-items: center;
  gap: var(--ems-space-2);
  margin-left: auto;
}
</style>
