<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">统计报表</span>
            <span class="card-sub">按统计期内已关闭故障工单实时聚合；除零指标显示「—」；可导出 Excel</span>
          </div>
          <div class="header-actions">
            <el-button :icon="Download" :loading="exporting" @click="onExport">导出 Excel</el-button>
            <el-button :icon="Refresh" @click="loadAll">刷新</el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" class="filter-form" @submit.prevent>
        <el-form-item label="统计期">
          <el-date-picker
            v-model="filters.dateRange"
            type="daterange"
            value-format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="结束日期"
            :clearable="false"
            style="width: 260px"
          />
        </el-form-item>
        <el-form-item label="车间">
          <el-select v-model="filters.deptId" placeholder="全部车间" clearable style="width: 150px">
            <el-option v-for="dept in depts" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="filters.categoryId" placeholder="全部分类" clearable style="width: 150px">
            <el-option v-for="cat in categories" :key="cat.id" :label="cat.name" :value="cat.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="activeTab === 'fault'" label="维度">
          <el-radio-group v-model="filters.dimension" @change="loadFault">
            <el-radio-button value="EQUIPMENT">设备</el-radio-button>
            <el-radio-button value="CATEGORY">分类</el-radio-button>
            <el-radio-button value="DEPT">车间</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>

      <!-- 汇总卡片（来自 /api/stat/overview，随筛选条件变化） -->
      <div v-loading="overviewLoading" class="summary-grid">
        <div class="summary-card">
          <div class="summary-label">故障次数</div>
          <div class="summary-value">{{ overview?.faultCount ?? '—' }}</div>
          <div class="summary-hint">统计范围内设备 {{ overview?.equipmentCount ?? '—' }} 台</div>
        </div>
        <div class="summary-card">
          <div class="summary-label">故障率</div>
          <div class="summary-value">{{ formatRate(overview?.faultRate) }}</div>
          <div class="summary-hint">故障次数 ÷ 设备台数</div>
        </div>
        <div class="summary-card">
          <div class="summary-label">累计停机</div>
          <div class="summary-value">
            {{ overview ? overview.totalDowntimeMinutes : '—' }}
            <span class="unit">分钟</span>
          </div>
          <div class="summary-hint">仅统计停机工单</div>
        </div>
        <div class="summary-card">
          <div class="summary-label">MTBF</div>
          <div class="summary-value">
            {{ formatNullable(overview?.mtbfHours) }}
            <span class="unit">小时</span>
          </div>
          <div class="summary-hint">运行时长 ÷ 故障次数</div>
        </div>
        <div class="summary-card">
          <div class="summary-label">MTTR</div>
          <div class="summary-value">
            {{ formatNullable(overview?.mttrHours) }}
            <span class="unit">小时</span>
          </div>
          <div class="summary-hint">平均修复时长</div>
        </div>
        <div class="summary-card">
          <div class="summary-label">响应时长</div>
          <div class="summary-value">
            {{ formatNullable(overview?.responseHours) }}
            <span class="unit">小时</span>
          </div>
          <div class="summary-hint">平均接单等待时长</div>
        </div>
        <div class="summary-card">
          <div class="summary-label">工单及时率</div>
          <div class="summary-value">{{ formatRate(overview?.timelyRate) }}</div>
          <div class="summary-hint">
            紧急已关闭 {{ overview?.urgentOrderCount ?? '—' }} 单，2 小时内关闭
            {{ overview?.timelyOrderCount ?? '—' }} 单
          </div>
        </div>
      </div>

      <el-tabs v-model="activeTab" class="report-tabs" @tab-change="onTabChange">
        <!-- 页签一：故障分析 -->
        <el-tab-pane label="故障分析" name="fault">
          <el-table v-loading="faultLoading" :data="faultRows" border stripe>
            <el-table-column label="维度" min-width="200">
              <template #default="{ row }">
                <span class="row-name">{{ row.dimensionName }}</span>
                <span v-if="row.dimensionCode" class="row-code">{{ row.dimensionCode }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="equipmentCount" label="设备台数" width="100" align="center" />
            <el-table-column prop="faultCount" label="故障次数" width="100" align="center" />
            <el-table-column label="故障率" width="100" align="right">
              <template #default="{ row }">{{ formatRate(row.faultRate) }}</template>
            </el-table-column>
            <el-table-column label="停机分钟" width="110" align="right">
              <template #default="{ row }">{{ row.downtimeMinutes }}</template>
            </el-table-column>
            <el-table-column label="MTBF（小时）" width="130" align="right">
              <template #default="{ row }">{{ formatNullable(row.mtbfHours) }}</template>
            </el-table-column>
            <el-table-column label="MTTR（小时）" width="130" align="right">
              <template #default="{ row }">{{ formatNullable(row.mttrHours) }}</template>
            </el-table-column>
            <el-table-column label="响应时长（小时）" width="150" align="right">
              <template #default="{ row }">{{ formatNullable(row.responseHours) }}</template>
            </el-table-column>
            <template #empty>
              <el-empty description="所选条件下暂无设备与故障数据" :image-size="80" />
            </template>
          </el-table>
        </el-tab-pane>

        <!-- 页签二：人员工作量 -->
        <el-tab-pane label="人员工作量" name="workload">
          <el-table v-loading="workloadLoading" :data="workloadRows" border stripe>
            <el-table-column prop="userName" label="技术员" min-width="140" />
            <el-table-column prop="acceptedCount" label="接单数" width="110" align="center" />
            <el-table-column prop="completedCount" label="完成数" width="110" align="center" />
            <el-table-column prop="closedCount" label="关闭数" width="110" align="center" />
            <el-table-column prop="rejectCount" label="驳回次数" width="110" align="center" />
            <el-table-column label="维修工时合计（小时）" width="190" align="right">
              <template #default="{ row }">{{ formatNullable(row.workHours) }}</template>
            </el-table-column>
            <template #empty>
              <el-empty description="所选条件下暂无人员工作量数据" :image-size="80" />
            </template>
          </el-table>
        </el-tab-pane>

        <!-- 页签三：备件消耗 -->
        <el-tab-pane label="备件消耗" name="parts">
          <div class="parts-summary-grid">
            <div class="summary-card">
              <div class="summary-label">消耗总数量</div>
              <div class="summary-value">{{ partsReport?.summary.totalQuantity ?? '—' }}</div>
              <div class="summary-hint">统计期内领用数量合计</div>
            </div>
            <div class="summary-card">
              <div class="summary-label">消耗总金额</div>
              <div class="summary-value">
                ¥{{ formatMoney(partsReport?.summary.totalAmount) }}
              </div>
              <div class="summary-hint">仅备件金额，不含人工成本</div>
            </div>
            <div class="summary-card">
              <div class="summary-label">缺件关闭工单数</div>
              <div class="summary-value">{{ partsReport?.summary.shortageOrderCount ?? '—' }}</div>
              <div class="summary-hint">缺件标记且已关闭</div>
            </div>
          </div>
          <el-table v-loading="partsLoading" :data="partsRows" border stripe>
            <el-table-column prop="partNo" label="备件编号" width="120" />
            <el-table-column prop="partName" label="备件名称" min-width="150" />
            <el-table-column label="规格型号" min-width="150">
              <template #default="{ row }">{{ row.spec || '—' }}</template>
            </el-table-column>
            <el-table-column prop="unit" label="单位" width="80" align="center" />
            <el-table-column prop="quantity" label="消耗数量" width="110" align="right" />
            <el-table-column label="消耗金额（元）" width="140" align="right">
              <template #default="{ row }">¥{{ formatMoney(row.amount) }}</template>
            </el-table-column>
            <template #empty>
              <el-empty description="所选条件下暂无备件消耗数据" :image-size="80" />
            </template>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, Refresh, Search } from '@element-plus/icons-vue'
import { fetchCategoryTree } from '@/api/equipment'
import {
  exportStatReport,
  fetchFaultReport,
  fetchPartsReport,
  fetchStatOverview,
  fetchWorkloadReport
} from '@/api/stat'
import { listDepartments } from '@/api/system'
import type {
  CategoryNode,
  Department,
  FaultRow,
  PartsReport,
  StatDimension,
  StatOverview,
  StatQueryParams,
  WorkloadRow
} from '@/types'
import { defaultStatRange, formatLocalDate, formatMoney, formatNullable, formatRate } from '@/utils/stat'

type TabName = 'fault' | 'workload' | 'parts'

const activeTab = ref<TabName>('fault')
const filters = reactive({
  dateRange: defaultStatRange(),
  deptId: null as number | null,
  categoryId: null as number | null,
  dimension: 'EQUIPMENT' as StatDimension
})

const depts = ref<Department[]>([])
const categories = ref<{ id: number; name: string }[]>([])

const overview = ref<StatOverview | null>(null)
const overviewLoading = ref(false)

const faultRows = ref<FaultRow[]>([])
const faultLoading = ref(false)
const workloadRows = ref<WorkloadRow[]>([])
const workloadLoading = ref(false)
const partsReport = ref<PartsReport | null>(null)
const partsLoading = ref(false)
const exporting = ref(false)

const partsRows = computed(() => partsReport.value?.rows ?? [])

function queryParams(): StatQueryParams {
  const range =
    filters.dateRange && filters.dateRange.length === 2
      ? filters.dateRange
      : defaultStatRange()
  return {
    startDate: range[0],
    endDate: range[1],
    deptId: filters.deptId,
    categoryId: filters.categoryId
  }
}

async function loadOverview() {
  overviewLoading.value = true
  try {
    overview.value = await fetchStatOverview(queryParams())
  } catch {
    overview.value = null
  } finally {
    overviewLoading.value = false
  }
}

async function loadFault() {
  faultLoading.value = true
  try {
    const report = await fetchFaultReport({ ...queryParams(), dimension: filters.dimension })
    faultRows.value = report.rows
  } catch {
    faultRows.value = []
  } finally {
    faultLoading.value = false
  }
}

async function loadWorkload() {
  workloadLoading.value = true
  try {
    const report = await fetchWorkloadReport(queryParams())
    workloadRows.value = report.rows
  } catch {
    workloadRows.value = []
  } finally {
    workloadLoading.value = false
  }
}

async function loadParts() {
  partsLoading.value = true
  try {
    partsReport.value = await fetchPartsReport(queryParams())
  } catch {
    partsReport.value = null
  } finally {
    partsLoading.value = false
  }
}

function loadTab() {
  if (activeTab.value === 'fault') return loadFault()
  if (activeTab.value === 'workload') return loadWorkload()
  return loadParts()
}

async function loadAll() {
  await Promise.all([loadOverview(), loadTab()])
}

function onSearch() {
  loadAll()
}

function onReset() {
  filters.dateRange = defaultStatRange()
  filters.deptId = null
  filters.categoryId = null
  filters.dimension = 'EQUIPMENT'
  loadAll()
}

function onTabChange() {
  loadTab()
}

async function onExport() {
  exporting.value = true
  try {
    const blob = await exportStatReport(activeTab.value, {
      ...queryParams(),
      dimension: filters.dimension
    })
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `stat-${activeTab.value}-${formatLocalDate(new Date())}.xlsx`
    document.body.appendChild(link)
    link.click()
    link.remove()
    URL.revokeObjectURL(url)
    ElMessage.success('报表已导出')
  } catch {
    // 错误提示由拦截器处理
  } finally {
    exporting.value = false
  }
}

function flattenCategories(nodes: CategoryNode[]): { id: number; name: string }[] {
  const list: { id: number; name: string }[] = []
  for (const node of nodes) {
    list.push({ id: node.id, name: node.name })
    if (node.children?.length) {
      list.push(...flattenCategories(node.children))
    }
  }
  return list
}

async function loadOptions() {
  const [deptResult, catResult] = await Promise.allSettled([
    listDepartments(),
    fetchCategoryTree()
  ])
  if (deptResult.status === 'fulfilled') {
    depts.value = deptResult.value
  }
  if (catResult.status === 'fulfilled') {
    categories.value = flattenCategories(catResult.value)
  }
}

onMounted(() => {
  loadOptions()
  loadAll()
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

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-form {
  margin-bottom: 8px;
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

.parts-summary-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 14px;
}

.summary-card {
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 12px 14px;
  background-color: #fafafa;
}

.summary-label {
  font-size: 12px;
  color: #909399;
}

.summary-value {
  margin-top: 6px;
  font-size: 22px;
  font-weight: 600;
  color: #303133;
  line-height: 1.3;
}

.summary-value .unit {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
  margin-left: 2px;
}

.summary-hint {
  margin-top: 4px;
  font-size: 12px;
  color: #c0c4cc;
}

.report-tabs {
  margin-top: 4px;
}

.row-name {
  color: #303133;
}

.row-code {
  margin-left: 8px;
  font-size: 12px;
  color: #909399;
}

@media (max-width: 1200px) {
  .summary-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
</style>
