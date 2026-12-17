<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">领用记录</span>
            <span class="card-sub">
              {{ isTechnician ? '仅显示本人领用的备件记录' : '全厂备件领用记录' }}
            </span>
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
        <el-form-item label="工单 ID">
          <el-input-number v-model="filters.workOrderId" :min="1" :controls="false" placeholder="全部" style="width: 120px" />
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
        <el-table-column prop="usedAt" label="领用时间" width="170" />
        <el-table-column label="工单号" min-width="170">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="goOrder(row as SpareUsageItem)">
              {{ row.orderNo || `工单#${row.workOrderId}` }}
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="equipmentName" label="设备" min-width="140">
          <template #default="{ row }">{{ row.equipmentName || '—' }}</template>
        </el-table-column>
        <el-table-column label="备件" min-width="180">
          <template #default="{ row }">
            <span>{{ row.partName || '—' }}</span>
            <span class="muted">（{{ row.partNo || '—' }}{{ row.spec ? ` · ${row.spec}` : '' }}）</span>
          </template>
        </el-table-column>
        <el-table-column prop="quantity" label="数量" width="80" align="center" />
        <el-table-column label="单价" width="100" align="right">
          <template #default="{ row }">¥{{ Number(row.unitPrice).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column label="金额" width="110" align="right">
          <template #default="{ row }">¥{{ Number(row.amount).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column prop="usedByName" label="领用人" width="100" />
        <template #empty>
          <el-empty description="暂无领用记录" :image-size="80" />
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
import { useRouter } from 'vue-router'
import { Refresh, Search } from '@element-plus/icons-vue'
import { pageParts, pageSpareUsages } from '@/api/spare'
import { useAuthStore } from '@/stores/auth'
import type { Part, SpareUsageItem } from '@/types'

const router = useRouter()
const auth = useAuthStore()
const isTechnician = computed(() => auth.role === 'TECHNICIAN')

const loading = ref(false)
const rows = ref<SpareUsageItem[]>([])
const total = ref(0)
const parts = ref<Part[]>([])
const query = reactive({ pageNum: 1, pageSize: 10 })
const filters = reactive({
  partId: null as number | null,
  workOrderId: null as number | null,
  dateRange: [] as string[]
})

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
    const page = await pageSpareUsages({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      partId: filters.partId,
      workOrderId: filters.workOrderId,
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
  filters.workOrderId = null
  filters.dateRange = []
  query.pageNum = 1
  loadData()
}

function onSizeChange() {
  query.pageNum = 1
  loadData()
}

function goOrder(row: SpareUsageItem) {
  if (row.workOrderId) {
    router.push(`/workorder/${row.workOrderId}`)
  }
}

onMounted(() => {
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
