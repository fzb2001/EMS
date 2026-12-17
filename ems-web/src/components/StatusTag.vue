<template>
  <span class="status-tag" :class="`status-tag--${tone}`">
    <span v-if="dot" class="status-tag__dot" aria-hidden="true" />
    {{ displayLabel }}
  </span>
</template>

<script setup lang="ts">
import { computed } from 'vue'

type Tone = 'primary' | 'success' | 'warning' | 'danger' | 'info' | 'neutral'
type Category = 'equipment' | 'workorder' | 'repair' | 'priority' | 'supplement' | 'pm' | 'generic'

interface StatusMeta {
  tone: Tone
  label: string
}

const props = withDefaults(
  defineProps<{
    value?: string
    label?: string
    category?: Category
    tone?: Tone
    dot?: boolean
  }>(),
  { category: 'generic', dot: true }
)

const STATUS_MAP: Record<Category, Record<string, StatusMeta>> = {
  equipment: {
    RUNNING: { tone: 'success', label: '运行中' },
    MAINTENANCE: { tone: 'warning', label: '维修中' },
    STOPPED: { tone: 'neutral', label: '停机' },
    SCRAPPED: { tone: 'danger', label: '报废' }
  },
  workorder: {
    PENDING: { tone: 'danger', label: '待派工' },
    ASSIGNED: { tone: 'info', label: '已派工' },
    IN_PROGRESS: { tone: 'primary', label: '维修中' },
    WAITING_CONFIRM: { tone: 'warning', label: '待确认' },
    CLOSED: { tone: 'success', label: '已关闭' },
    CANCELLED: { tone: 'neutral', label: '已取消' }
  },
  repair: {
    SUBMITTED: { tone: 'success', label: '已提交' },
    CANCELLED: { tone: 'neutral', label: '已撤销' }
  },
  priority: {
    URGENT: { tone: 'danger', label: '紧急' },
    NORMAL: { tone: 'primary', label: '普通' },
    LOW: { tone: 'neutral', label: '低' }
  },
  supplement: {
    PENDING_APPROVAL: { tone: 'warning', label: '待审批' },
    MERGED: { tone: 'success', label: '已并入' },
    REJECTED: { tone: 'danger', label: '已驳回' },
    WITHDRAWN: { tone: 'neutral', label: '已撤回' },
    INVALID: { tone: 'neutral', label: '已失效' }
  },
  pm: {
    ACTIVE: { tone: 'success', label: '启用' },
    SUSPENDED: { tone: 'warning', label: '已挂起' },
    DISABLED: { tone: 'neutral', label: '已停用' }
  },
  generic: {
    success: { tone: 'success', label: '正常' },
    warning: { tone: 'warning', label: '警告' },
    danger: { tone: 'danger', label: '故障' },
    info: { tone: 'info', label: '提示' },
    neutral: { tone: 'neutral', label: '停用' },
    primary: { tone: 'primary', label: '进行中' }
  }
}

const meta = computed<StatusMeta>(() => {
  if (props.tone) {
    return { tone: props.tone, label: props.value ?? '' }
  }
  const key = props.value ?? ''
  return STATUS_MAP[props.category]?.[key] ?? { tone: 'neutral', label: key }
})

const tone = computed<Tone>(() => meta.value.tone)
const displayLabel = computed(() => props.label || meta.value.label || '—')
</script>

<style scoped>
.status-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 10px;
  border-radius: var(--ems-radius-pill);
  border: 1px solid transparent;
  font-size: var(--ems-text-xs);
  font-weight: 500;
  line-height: 20px;
  white-space: nowrap;
}

.status-tag__dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background-color: currentColor;
  flex-shrink: 0;
}

.status-tag--primary {
  color: var(--ems-primary);
  background-color: var(--ems-primary-soft);
  border-color: var(--ems-primary-border);
}

.status-tag--success {
  color: var(--ems-success);
  background-color: var(--ems-success-soft);
  border-color: var(--ems-success-border);
}

.status-tag--warning {
  color: var(--ems-warning);
  background-color: var(--ems-warning-soft);
  border-color: var(--ems-warning-border);
}

.status-tag--danger {
  color: var(--ems-danger);
  background-color: var(--ems-danger-soft);
  border-color: var(--ems-danger-border);
}

.status-tag--info {
  color: var(--ems-info);
  background-color: var(--ems-info-soft);
  border-color: var(--ems-info-border);
}

.status-tag--neutral {
  color: var(--ems-neutral);
  background-color: var(--ems-neutral-soft);
  border-color: var(--ems-neutral-border);
}
</style>
