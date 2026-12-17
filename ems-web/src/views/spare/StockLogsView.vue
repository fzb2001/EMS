<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">库存流水</span>
            <span class="card-sub">入库 / 领用 / 调整全量流水</span>
          </div>
          <el-button :icon="Refresh" @click="loadData">刷新</el-button>
        </div>
      </template>

      <el-form :inline="true" class="filter-form" @submit.prevent>
        <el-form-item label="备件">
          <el-select v-model="filters.partId" placeholder="全部" clearable filterable style="width: 200px">
            <el-option
              v-for="part in parts"
              :key="part.id"
              :label="`${part.partNo} ${part.name}`"
              :value="part.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="filters.changeType" placeholder="全部" clearable style="width: 120px">
            <el-option v-for="opt in changeTypeOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="日期">
          <el-date-picker
            v-model="filters.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            style="width: 240px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="createdAt" label="时间" width="170" />
        <el-table-column label="备件" min-width="180">
          <template #default="{ row }">
            <span>{{ row.partName || '—' }}</span>
            <span class="muted">（{{ row.partNo || '—' }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="logTagType(row.changeType)">{{ row.changeTypeLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="quantity" label="变动数量" width="100" align="center" />
        <el-table-column label="变更前 → 变更后" width="150" align="center">
          <template #default="{ row }">{{ row.beforeQty }} → {{ row.afterQty }}</template>
        </el-table-column>
        <el-table-column prop="operatorName" label="操作人" width="110" />
        <el-table-column prop="remark" label="备注" min-width="160">
          <template #default="{ row }">{{ row.remark || '—' }}</template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无库存流水" :image-size="80" />
        </template>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          background
          layout="total, sizes, prev, pager, next"
          :total="total"
          :page-sizes="[10, 20, 50]"
          @current-change="loadData"
          @size-change="onSizeChange"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { Refresh, Search } from '@element-plus/icons-vue'
import { pageParts, pageStockLogs } from '@/api/spare'
import { useMetaStore } from '@/stores/meta'
import type { Part, StockLogItem } from '@/types'

const metaStore = useMetaStore()
const changeTypeOptions = computed(() => metaStore.options('stockChangeType'))

const loading = ref(false)
const rows = ref<StockLogItem[]>([])
const total = ref(0)
const parts = ref<Part[]>([])
const query = reactive({ pageNum: 1, pageSize: 10 })
const filters = reactive({
  partId: null as number | null,
  changeType: '' as 'IN' | 'OUT' | 'ADJUST' | '',
  dateRange: [] as string[]
})

function logTagType(type: string): 'success' | 'warning' | 'danger' | 'info' {
  if (type === 'IN') return 'success'
  if (type === 'OUT') return 'danger'
  if (type === 'ADJUST') return 'warning'
  return 'info'
}

async function loadParts() {
  try {
    const page = await pageParts({ pageNum: 1, pageSize: 100 })
    parts.value = page.list
  } catch {
    parts.value = []
  }
}

async function loadData() {
  loading.value = true
  try {
    const page = await pageStockLogs({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      partId: filters.partId,
      changeType: filters.changeType || undefined,
      startDate: filters.dateRange?.[0] || undefined,
      endDate: filters.dateRange?.[1] || undefined
    })
    rows.value = page.list
    total.value = page.total
  } catch {
    // 拦截器已提示
  } finally {
    loading.value = false
  }
}

function onSearch() {
  query.pageNum = 1
  loadData()
}

function onReset() {
  filters.partId = null
  filters.changeType = ''
  filters.dateRange = []
  query.pageNum = 1
  loadData()
}

function onSizeChange() {
  query.pageNum = 1
  loadData()
}

onMounted(() => {
  metaStore.loadEnums().catch(() => undefined)
  loadParts()
  loadData()
})
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.card-title {
  font-size: 16px;
  font-weight: 600;
}

.card-sub {
  margin-left: 12px;
  font-size: 12px;
  color: #909399;
  font-weight: 400;
}

.filter-form {
  margin-bottom: 4px;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.muted {
  color: #909399;
  font-size: 12px;
}
</style>
