<template>
  <div class="page-header">
    <div class="page-header__info">
      <span class="page-header__accent" aria-hidden="true" />
      <div class="page-header__text">
        <div class="page-header__title-row">
          <h1 class="page-header__title">{{ title }}</h1>
          <slot name="badge" />
        </div>
        <p v-if="description" class="page-header__desc">{{ description }}</p>
      </div>
    </div>
    <div v-if="$slots.default" class="page-header__actions">
      <slot />
    </div>
  </div>
</template>

<script setup lang="ts">
defineProps<{
  title: string
  description?: string
}>()
</script>

<style scoped>
.page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--ems-space-4);
  margin-bottom: var(--ems-space-4);
}

.page-header__info {
  display: flex;
  align-items: center;
  gap: var(--ems-space-3);
  min-width: 0;
}

.page-header__accent {
  width: 3px;
  height: 22px;
  flex-shrink: 0;
  border-radius: var(--ems-radius-pill);
  background: linear-gradient(180deg, var(--ems-primary) 0%, #60a5fa 100%);
}

.page-header__text {
  min-width: 0;
}

.page-header__title-row {
  display: flex;
  align-items: center;
  gap: var(--ems-space-2);
}

.page-header__title {
  margin: 0;
  font-size: var(--ems-text-xl);
  font-weight: 600;
  line-height: 1.4;
  color: var(--ems-text);
}

.page-header__desc {
  margin: 4px 0 0;
  font-size: var(--ems-text-sm);
  color: var(--ems-text-muted);
  line-height: 1.5;
}

.page-header__actions {
  display: flex;
  align-items: center;
  gap: var(--ems-space-2);
  flex-shrink: 0;
}

@media (max-width: 1400px) {
  .page-header__desc {
    max-width: 620px;
  }
}
</style>
