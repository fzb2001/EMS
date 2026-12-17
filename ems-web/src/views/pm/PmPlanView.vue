<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">预防性维护</span>
            <span class="card-sub">
              PM 计划每日 00:05 自动扫描到期生成工单；连续顺延超 3 个周期或逾期时通知设备管理员
            </span>
          </div>
          <div class="header-actions">
            <el-button :icon="Document" @click="openLogs()">生成记录</el-button>
            <el-button type="primary" :icon="Plus" @click="openCreate">新增计划</el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" class="filter-form" @submit.prevent>
        <el-form-item label="关键字">
          <el-input
            v-model="filters.keyword"
            placeholder="计划名称 / 设备编码 / 设备名称"
            clearable
            style="width: 240px"
            @keyup.enter="onSearch"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" placeholder="全部状态" clearable style="width: 140px">
            <el-option label="启用" value="ACTIVE" />
            <el-option label="已挂起" value="SUSPENDED" />
            <el-option label="已停用" value="DISABLED" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column label="计划名称" min-width="170">
          <template #default="{ row }">
            <div class="plan-name">
              <span>{{ row.name }}</span>
              <el-tag :type="pmStatusTagType(row.status)" size="small">{{ row.statusLabel }}</el-tag>
              <el-tag v-if="row.overdue" type="danger" size="small" effect="dark">逾期</el-tag>
            </div>
            <div v-if="row.overdue && row.overdueSince" class="plan-sub">逾期起始：{{ row.overdueSince }}</div>
          </template>
        </el-table-column>
        <el-table-column label="关联设备" min-width="140">
          <template #default="{ row }">
            <div>{{ row.equipmentName || '—' }}</div>
            <div class="plan-sub">{{ row.equipmentCode || '' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="维护项目" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.maintainItems }}</template>
        </el-table-column>
        <el-table-column label="周期 / 下次到期日" width="130" align="center">
          <template #default="{ row }">
            <div>每 {{ row.cycleDays }} 天</div>
            <div class="plan-sub" :class="{ 'due-overdue': row.overdue }">{{ row.nextDueDate }}</div>
          </template>
        </el-table-column>
        <el-table-column label="负责人" width="78">
          <template #default="{ row }">{{ row.ownerName || '—' }}</template>
        </el-table-column>
        <el-table-column label="顺延" width="64" align="center">
          <template #default="{ row }">
            <el-tooltip content="连续顺延周期数（超过 3 个周期通知人工决策）" placement="top">
              <span :class="{ 'skip-warn': row.skipCount > 0 }">{{ row.skipCount }}</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="执行率" width="104" align="center">
          <template #default="{ row }">
            {{ formatExecutionRate(row.closedCount, row.generatedCount) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="206" fixed="right">
          <template #default="{ row }">
            <div class="action-cell">
              <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
              <el-button
                v-if="row.status === 'ACTIVE'"
                link
                type="primary"
                size="small"
                @click="onGenerate(row)"
              >
                手动生成
              </el-button>
              <el-button link type="primary" size="small" @click="openLogs(row)">生成记录</el-button>
              <el-button
                link
                :type="row.status === 'ACTIVE' ? 'warning' : 'success'"
                size="small"
                @click="onToggleStatus(row)"
              >
                {{ row.status === 'ACTIVE' ? '停用' : '启用' }}
              </el-button>
              <el-button link type="danger" size="small" @click="onDelete(row)">删除</el-button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无 PM 计划，点击「新增计划」创建" :image-size="80" />
        </template>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="query.pageNum"
          v-model:page-size="query.pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="loadData"
          @size-change="onSizeChange"
        />
      </div>
    </el-card>

    <!-- 新增 / 编辑计划 -->
    <el-dialog
      v-model="formVisible"
      :title="formMode === 'create' ? '新增 PM 计划' : '编辑 PM 计划'"
      width="560px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="96px">
        <el-form-item label="关联设备" prop="equipmentId">
          <el-select
            v-model="form.equipmentId"
            filterable
            :disabled="formMode === 'edit'"
            placeholder="请选择设备"
            style="width: 100%"
          >
            <el-option
              v-for="eq in equipmentOptions"
              :key="eq.id"
              :label="`${eq.code} ${eq.name}`"
              :value="eq.id"
            />
          </el-select>
          <div v-if="formMode === 'edit'" class="form-tip">关联设备不可修改；如需更换请停用原计划后新建计划</div>
        </el-form-item>
        <el-form-item label="计划名称" prop="name">
          <el-input v-model="form.name" maxlength="64" show-word-limit placeholder="如：数控机床周保养" />
        </el-form-item>
        <el-form-item label="维护项目" prop="maintainItems">
          <el-input
            v-model="form.maintainItems"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="如：更换润滑油、检查皮带张紧度、清理散热滤网"
          />
        </el-form-item>
        <el-form-item label="周期（天）" prop="cycleDays">
          <el-input-number v-model="form.cycleDays" :min="1" :max="3650" :step="1" />
        </el-form-item>
        <el-form-item label="下次到期日" prop="nextDueDate">
          <el-date-picker
            v-model="form.nextDueDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选择下次到期日"
            style="width: 100%"
          />
          <div v-if="formMode === 'edit'" class="form-tip">
            修改周期时：已生成过的计划按「上次生成日期 + 新周期」重算；直接修改到期日则按所填日期生效
          </div>
        </el-form-item>
        <el-form-item label="负责人">
          <el-select v-model="form.ownerId" clearable filterable placeholder="选填" style="width: 100%">
            <el-option v-for="user in technicians" :key="user.id" :label="user.realName" :value="user.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>

    <!-- 生成记录 -->
    <el-dialog v-model="logsVisible" :title="logsTitle" width="980px" destroy-on-close>
      <el-form :inline="true" class="filter-form" @submit.prevent>
        <el-form-item label="结果">
          <el-select v-model="logsQuery.result" placeholder="全部结果" clearable style="width: 170px">
            <el-option label="已生成" value="GENERATED" />
            <el-option label="上期未完成顺延" value="SKIPPED_UNFINISHED" />
            <el-option label="设备被占用顺延" value="SKIPPED_OCCUPIED" />
            <el-option label="设备不可用挂起" value="SKIPPED_DEVICE_UNAVAILABLE" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="!logsQuery.planId" label="关键字">
          <el-input
            v-model="logsQuery.keyword"
            placeholder="计划名称 / 设备"
            clearable
            style="width: 200px"
            @keyup.enter="onLogsSearch"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onLogsSearch">查询</el-button>
        </el-form-item>
      </el-form>
      <el-table v-loading="logsLoading" :data="logsRows" border stripe max-height="460">
        <el-table-column prop="dueDate" label="到期日" width="110" align="center" />
        <el-table-column prop="planName" label="计划名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="设备" min-width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.equipmentName || '—' }}</template>
        </el-table-column>
        <el-table-column label="结果" width="150" align="center">
          <template #default="{ row }">
            <el-tag :type="pmResultTagType(row.result)" size="small">{{ row.resultLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="工单号" width="160">
          <template #default="{ row }">
            <el-link
              v-if="row.workOrderNo && row.workOrderId"
              type="primary"
              :underline="false"
              @click="goOrder(row.workOrderId)"
            >
              {{ row.workOrderNo }}
            </el-link>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column prop="reason" label="说明" min-width="180" show-overflow-tooltip />
        <el-table-column prop="createdAt" label="记录时间" width="160" />
        <template #empty>
          <el-empty description="暂无生成记录" :image-size="70" />
        </template>
      </el-table>
      <div class="pagination">
        <el-pagination
          v-model:current-page="logsQuery.pageNum"
          v-model:page-size="logsQuery.pageSize"
          :total="logsTotal"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @current-change="loadLogs"
          @size-change="onLogsSizeChange"
        />
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Document, Plus, Refresh, Search } from '@element-plus/icons-vue'
import { pageEquipments } from '@/api/equipment'
import {
  changePmPlanStatus,
  createPmPlan,
  deletePmPlan,
  generatePmOrder,
  pagePmLogs,
  pagePmPlans,
  updatePmPlan
} from '@/api/pm'
import { fetchTechnicians } from '@/api/system'
import type {
  Equipment,
  PmGenerationLog,
  PmPlan,
  PmPlanPayload,
  PmPlanStatusValue,
  UserOption
} from '@/types'
import { formatExecutionRate, pmResultTagType, pmStatusTagType } from '@/utils/pm'
import { formatLocalDate } from '@/utils/stat'

const router = useRouter()

const loading = ref(false)
const rows = ref<PmPlan[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10 })
const filters = reactive({ keyword: '', status: '' as PmPlanStatusValue | '' })

const equipmentOptions = ref<Equipment[]>([])
const technicians = ref<UserOption[]>([])

const formVisible = ref(false)
const formMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const formRef = ref<FormInstance>()
const submitting = ref(false)
const form = reactive({
  equipmentId: null as number | null,
  name: '',
  maintainItems: '',
  cycleDays: 7,
  nextDueDate: '',
  ownerId: null as number | null
})
const formRules: FormRules = {
  equipmentId: [{ required: true, message: '请选择关联设备', trigger: 'change' }],
  name: [
    { required: true, message: '请填写计划名称', trigger: 'blur' },
    { max: 64, message: '计划名称不能超过 64 个字符', trigger: 'blur' }
  ],
  maintainItems: [
    { required: true, message: '请填写维护项目', trigger: 'blur' },
    { max: 1000, message: '维护项目不能超过 1000 个字符', trigger: 'blur' }
  ],
  cycleDays: [{ required: true, message: '请填写周期天数', trigger: 'change' }],
  nextDueDate: [{ required: true, message: '请选择下次到期日', trigger: 'change' }]
}

const logsVisible = ref(false)
const logsTitle = ref('PM 生成记录')
const logsLoading = ref(false)
const logsRows = ref<PmGenerationLog[]>([])
const logsTotal = ref(0)
const logsQuery = reactive({
  pageNum: 1,
  pageSize: 10,
  planId: null as number | null,
  result: '',
  keyword: ''
})


async function loadData() {
  loading.value = true
  try {
    const page = await pagePmPlans({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: filters.keyword.trim() || undefined,
      status: filters.status || undefined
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
  filters.keyword = ''
  filters.status = ''
  query.pageNum = 1
  loadData()
}

function onSizeChange() {
  query.pageNum = 1
  loadData()
}

function resetForm() {
  form.equipmentId = null
  form.name = ''
  form.maintainItems = ''
  form.cycleDays = 7
  form.nextDueDate = formatLocalDate(new Date())
  form.ownerId = null
  editingId.value = null
}

function openCreate() {
  formMode.value = 'create'
  resetForm()
  formVisible.value = true
}

function openEdit(row: PmPlan) {
  formMode.value = 'edit'
  editingId.value = row.id
  form.equipmentId = row.equipmentId
  form.name = row.name
  form.maintainItems = row.maintainItems
  form.cycleDays = row.cycleDays
  form.nextDueDate = row.nextDueDate
  form.ownerId = row.ownerId
  formVisible.value = true
}

function buildPayload(): PmPlanPayload {
  return {
    equipmentId: form.equipmentId,
    name: form.name.trim(),
    maintainItems: form.maintainItems.trim(),
    cycleDays: form.cycleDays,
    nextDueDate: form.nextDueDate,
    ownerId: form.ownerId
  }
}

async function submitForm() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    return
  }
  submitting.value = true
  try {
    if (formMode.value === 'create') {
      await createPmPlan(buildPayload())
      ElMessage.success('PM 计划已创建')
    } else if (editingId.value != null) {
      await updatePmPlan(editingId.value, buildPayload())
      ElMessage.success('PM 计划已更新')
    }
    formVisible.value = false
    loadData()
  } catch {
    // 保留弹窗与输入，错误提示由拦截器处理
  } finally {
    submitting.value = false
  }
}

async function onToggleStatus(row: PmPlan) {
  const target: PmPlanStatusValue = row.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  const actionText = target === 'DISABLED' ? '停用' : '启用'
  try {
    await ElMessageBox.confirm(
      target === 'DISABLED'
        ? `确认停用计划「${row.name}」吗？停用后不再生成新工单，已生成且未关闭的工单仍可继续流转。`
        : `确认启用计划「${row.name}」吗？`,
      `${actionText}计划`,
      { confirmButtonText: `确认${actionText}`, cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    const updated = await changePmPlanStatus(row.id, target)
    if (target === 'ACTIVE' && updated.status === 'SUSPENDED') {
      ElMessage.warning('设备当前不可用，计划保持挂起；设备恢复后自动启用')
    } else {
      ElMessage.success(`计划已${actionText}`)
    }
    loadData()
  } catch {
    // 已提示
  }
}

async function onGenerate(row: PmPlan) {
  try {
    await ElMessageBox.confirm(
      `确认立即为计划「${row.name}」手动生成 PM 工单吗？生成后下次到期日（${row.nextDueDate}）按周期 ${row.cycleDays} 天顺延。`,
      '手动生成 PM 工单',
      { confirmButtonText: '确认生成', cancelButtonText: '取消', type: 'info' }
    )
  } catch {
    return
  }
  try {
    const result = await generatePmOrder(row.id)
    const assignText = result.assigneeName ? `已派给 ${result.assigneeName}` : '暂无值班技术员，待人工调度'
    ElMessage.success(`已生成 PM 工单 ${result.orderNo}（${assignText}），下次到期日 ${result.nextDueDate}`)
    loadData()
  } catch {
    // 已提示
  }
}

async function onDelete(row: PmPlan) {
  try {
    await ElMessageBox.confirm(
      `确认删除计划「${row.name}」吗？删除等同停用，已生成的工单不受影响。`,
      '删除 PM 计划',
      { confirmButtonText: '确认删除', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await deletePmPlan(row.id)
    ElMessage.success('PM 计划已删除')
    loadData()
  } catch {
    // 已提示
  }
}

function openLogs(row?: PmPlan) {
  logsQuery.planId = row ? row.id : null
  logsQuery.result = ''
  logsQuery.keyword = ''
  logsQuery.pageNum = 1
  logsTitle.value = row ? `生成记录 · ${row.name}` : 'PM 生成记录'
  logsVisible.value = true
  loadLogs()
}

async function loadLogs() {
  logsLoading.value = true
  try {
    const page = await pagePmLogs({
      pageNum: logsQuery.pageNum,
      pageSize: logsQuery.pageSize,
      planId: logsQuery.planId,
      result: logsQuery.result || undefined,
      keyword: logsQuery.keyword.trim() || undefined
    })
    logsRows.value = page.list
    logsTotal.value = page.total
  } catch {
    logsRows.value = []
    logsTotal.value = 0
  } finally {
    logsLoading.value = false
  }
}

function onLogsSearch() {
  logsQuery.pageNum = 1
  loadLogs()
}

function onLogsSizeChange() {
  logsQuery.pageNum = 1
  loadLogs()
}

function goOrder(id: number) {
  logsVisible.value = false
  router.push(`/workorder/${id}`)
}

async function loadOptions() {
  const [eqResult, techResult] = await Promise.allSettled([
    pageEquipments({ pageNum: 1, pageSize: 100 }),
    fetchTechnicians()
  ])
  if (eqResult.status === 'fulfilled') {
    equipmentOptions.value = eqResult.value.list
  }
  if (techResult.status === 'fulfilled') {
    technicians.value = techResult.value
  }
}

onMounted(() => {
  loadOptions()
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

.header-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-form {
  margin-bottom: 8px;
}

.plan-name {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  color: #303133;
}

.plan-sub {
  margin-top: 2px;
  font-size: 12px;
  color: #909399;
}

.due-overdue {
  color: #f56c6c;
  font-weight: 600;
}

.skip-warn {
  color: #e6a23c;
  font-weight: 600;
}

.action-cell {
  display: flex;
  flex-wrap: wrap;
  gap: 2px 10px;
}

.form-tip {
  width: 100%;
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
  line-height: 1.5;
}

.pagination {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
</style>
