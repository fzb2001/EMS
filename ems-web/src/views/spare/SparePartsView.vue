<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">备件台账</span>
            <span class="card-sub">
              {{ canManage ? '维护备件、库存调整与流水' : '备件库存只读视图' }}
            </span>
          </div>
          <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新增备件</el-button>
        </div>
      </template>

      <el-form :inline="true" class="filter-form" @submit.prevent>
        <el-form-item label="关键字">
          <el-input
            v-model="filters.keyword"
            placeholder="编号 / 名称 / 规格"
            clearable
            style="width: 200px"
            @keyup.enter="onSearch"
          />
        </el-form-item>
        <el-form-item>
          <el-checkbox v-model="filters.lowStock">仅看低库存/零库存</el-checkbox>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="partNo" label="备件编号" width="120" />
        <el-table-column prop="name" label="名称" min-width="150" />
        <el-table-column prop="spec" label="规格型号" min-width="140">
          <template #default="{ row }">{{ row.spec || '—' }}</template>
        </el-table-column>
        <el-table-column prop="unit" label="单位" width="80" align="center" />
        <el-table-column label="单价" width="110" align="right">
          <template #default="{ row }">¥{{ Number(row.price).toFixed(2) }}</template>
        </el-table-column>
        <el-table-column label="当前库存" width="110" align="center">
          <template #default="{ row }">
            <span :class="{ 'low-stock': row.lowStock }">{{ row.stockQty }}</span>
            <el-tag v-if="row.stockQty === 0" size="small" type="danger" class="stock-tag">缺货</el-tag>
            <el-tag v-else-if="row.lowStock" size="small" type="warning" class="stock-tag">低库存</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="safetyStock" label="安全库存" width="100" align="center" />
        <el-table-column label="操作" :width="canManage ? 230 : 100" fixed="right">
          <template #default="{ row }">
            <template v-if="canManage">
              <el-button link type="primary" size="small" @click="openEdit(row as Part)">编辑</el-button>
              <el-button link type="primary" size="small" @click="openAdjust(row as Part)">库存调整</el-button>
              <el-button link type="primary" size="small" @click="openLogs(row as Part)">流水</el-button>
              <el-button link type="danger" size="small" @click="onDelete(row as Part)">删除</el-button>
            </template>
            <el-button v-else-if="canViewLogs" link type="primary" size="small" @click="openLogs(row as Part)">
              流水
            </el-button>
            <span v-else class="muted">只读</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无备件" :image-size="80" />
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

    <!-- 新增 / 编辑 -->
    <el-dialog v-model="formVisible" :title="editingId ? '编辑备件' : '新增备件'" width="480px" @closed="resetForm">
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="名称" required :error="formErrors.name">
          <el-input v-model="form.name" maxlength="64" placeholder="如：主轴轴承" @input="formErrors.name = ''" />
        </el-form-item>
        <el-form-item label="规格型号">
          <el-input v-model="form.spec" maxlength="128" placeholder="如：SKF-6205" />
        </el-form-item>
        <el-form-item label="单位">
          <el-input v-model="form.unit" maxlength="16" placeholder="默认：个" />
        </el-form-item>
        <el-form-item label="单价" required :error="formErrors.price">
          <el-input-number v-model="form.price" :min="0" :precision="2" :step="1" style="width: 180px" />
        </el-form-item>
        <el-form-item v-if="!editingId" label="初始库存" :error="formErrors.stockQty">
          <el-input-number v-model="form.stockQty" :min="0" :step="1" style="width: 180px" />
        </el-form-item>
        <el-form-item v-else label="当前库存">
          <span>{{ editingStock }}</span>
          <span class="muted form-tip">（库存请通过「库存调整」修改）</span>
        </el-form-item>
        <el-form-item label="安全库存" :error="formErrors.safetyStock">
          <el-input-number v-model="form.safetyStock" :min="0" :step="1" style="width: 180px" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>

    <!-- 库存调整 -->
    <el-dialog v-model="adjustVisible" :title="`库存调整 · ${adjustPart?.name ?? ''}`" width="480px" @closed="resetAdjust">
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="备件">
          <span>{{ adjustPart?.partNo }} · 当前库存 {{ adjustPart?.stockQty }}</span>
        </el-form-item>
        <el-form-item label="调整类型" required>
          <el-radio-group v-model="adjustForm.changeType" @change="adjustError = ''">
            <el-radio-button value="IN">入库（补货）</el-radio-button>
            <el-radio-button value="ADJUST">盘点调整（差值）</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="adjustForm.changeType === 'IN' ? '入库数量' : '调整差值'" required>
          <el-input-number
            v-model="adjustForm.quantity"
            :min="adjustForm.changeType === 'IN' ? 1 : -999999"
            :step="1"
            style="width: 180px"
            @change="adjustError = ''"
          />
          <span v-if="adjustForm.changeType === 'ADJUST'" class="muted form-tip">正数盘盈、负数盘亏</span>
        </el-form-item>
        <el-form-item label="备注" required>
          <el-input
            v-model="adjustForm.remark"
            type="textarea"
            :rows="2"
            maxlength="255"
            placeholder="如：采购入库 / 盘点盘亏"
            @input="adjustError = ''"
          />
        </el-form-item>
        <div v-if="adjustError" class="form-error">{{ adjustError }}</div>
      </el-form>
      <template #footer>
        <el-button @click="adjustVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitAdjust">确认调整</el-button>
      </template>
    </el-dialog>

    <!-- 流水 -->
    <el-dialog v-model="logsVisible" :title="`库存流水 · ${logsPart?.partNo ?? ''} ${logsPart?.name ?? ''}`" width="760px">
      <el-table v-loading="logsLoading" :data="logs" border stripe size="small">
        <el-table-column prop="createdAt" label="时间" width="165" />
        <el-table-column label="类型" width="80" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="logTagType(row.changeType)">{{ row.changeTypeLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="quantity" label="变动数量" width="90" align="center" />
        <el-table-column label="变更前 → 变更后" width="130" align="center">
          <template #default="{ row }">{{ row.beforeQty }} → {{ row.afterQty }}</template>
        </el-table-column>
        <el-table-column prop="operatorName" label="操作人" width="100" />
        <el-table-column prop="remark" label="备注" min-width="140">
          <template #default="{ row }">{{ row.remark || '—' }}</template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无库存流水" :image-size="70" />
        </template>
      </el-table>
      <div class="pagination">
        <el-pagination
          v-model:current-page="logsQuery.pageNum"
          v-model:page-size="logsQuery.pageSize"
          background
          layout="total, prev, pager, next"
          :total="logsTotal"
          :page-sizes="[10, 20]"
          @current-change="loadLogs"
        />
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  adjustPartStock,
  createPart,
  deletePart,
  fetchPartLogs,
  pageParts,
  updatePart
} from '@/api/spare'
import { useAuthStore } from '@/stores/auth'
import type { Part, StockLogItem } from '@/types'

const auth = useAuthStore()
const canManage = computed(() => auth.role === 'EQUIP_MANAGER')
const canViewLogs = computed(() => auth.role === 'EQUIP_MANAGER' || auth.role === 'ADMIN')

const loading = ref(false)
const rows = ref<Part[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10 })
const filters = reactive({ keyword: '', lowStock: false })
const submitting = ref(false)

async function loadData() {
  loading.value = true
  try {
    const page = await pageParts({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: filters.keyword.trim() || undefined,
      lowStock: filters.lowStock || undefined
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
  filters.lowStock = false
  query.pageNum = 1
  loadData()
}

function onSizeChange() {
  query.pageNum = 1
  loadData()
}

// ---------- 新增 / 编辑 ----------
const formVisible = ref(false)
const editingId = ref<number | null>(null)
const editingStock = ref(0)
const form = reactive({
  name: '',
  spec: '',
  unit: '个',
  price: 0,
  stockQty: 0,
  safetyStock: 0
})
const formErrors = reactive({ name: '', price: '', stockQty: '', safetyStock: '' })

function resetForm() {
  editingId.value = null
  form.name = ''
  form.spec = ''
  form.unit = '个'
  form.price = 0
  form.stockQty = 0
  form.safetyStock = 0
  formErrors.name = ''
  formErrors.price = ''
  formErrors.stockQty = ''
  formErrors.safetyStock = ''
}

function openCreate() {
  resetForm()
  formVisible.value = true
}

function openEdit(row: Part) {
  resetForm()
  editingId.value = row.id
  editingStock.value = row.stockQty
  form.name = row.name
  form.spec = row.spec ?? ''
  form.unit = row.unit
  form.price = Number(row.price)
  form.safetyStock = row.safetyStock
  formVisible.value = true
}

async function submitForm() {
  formErrors.name = ''
  formErrors.price = ''
  formErrors.stockQty = ''
  formErrors.safetyStock = ''
  if (!form.name.trim()) {
    formErrors.name = '请填写备件名称'
    return
  }
  if (form.price == null || form.price < 0) {
    formErrors.price = '单价不能为负'
    return
  }
  if (form.safetyStock < 0) {
    formErrors.safetyStock = '安全库存不能为负'
    return
  }
  if (!editingId.value && form.stockQty < 0) {
    formErrors.stockQty = '库存数量不能为负'
    return
  }
  submitting.value = true
  try {
    if (editingId.value) {
      await updatePart(editingId.value, {
        name: form.name.trim(),
        spec: form.spec.trim() || undefined,
        unit: form.unit.trim() || '个',
        price: form.price,
        safetyStock: form.safetyStock
      })
      ElMessage.success('备件已更新')
    } else {
      await createPart({
        name: form.name.trim(),
        spec: form.spec.trim() || undefined,
        unit: form.unit.trim() || '个',
        price: form.price,
        stockQty: form.stockQty,
        safetyStock: form.safetyStock
      })
      ElMessage.success('备件已新增')
    }
    formVisible.value = false
    query.pageNum = 1
    await loadData()
  } catch {
    // 拦截器已提示
  } finally {
    submitting.value = false
  }
}

async function onDelete(row: Part) {
  try {
    await ElMessageBox.confirm(`确定删除备件「${row.name}」吗？`, '删除备件', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await deletePart(row.id)
    ElMessage.success('备件已删除')
    await loadData()
  } catch {
    // 拦截器已提示（存在领用记录时后端拒绝）
  }
}

// ---------- 库存调整 ----------
const adjustVisible = ref(false)
const adjustPart = ref<Part | null>(null)
const adjustError = ref('')
const adjustForm = reactive({ changeType: 'IN' as 'IN' | 'ADJUST', quantity: 1, remark: '' })

function resetAdjust() {
  adjustPart.value = null
  adjustForm.changeType = 'IN'
  adjustForm.quantity = 1
  adjustForm.remark = ''
  adjustError.value = ''
}

function openAdjust(row: Part) {
  resetAdjust()
  adjustPart.value = row
  adjustVisible.value = true
}

async function submitAdjust() {
  if (!adjustPart.value) return
  adjustError.value = ''
  if (adjustForm.quantity == null) {
    adjustError.value = '请填写调整数量'
    return
  }
  if (adjustForm.changeType === 'IN' && adjustForm.quantity <= 0) {
    adjustError.value = '入库数量必须大于 0'
    return
  }
  if (adjustForm.changeType === 'ADJUST' && adjustForm.quantity === 0) {
    adjustError.value = '调整数量不能为 0'
    return
  }
  if (!adjustForm.remark.trim()) {
    adjustError.value = '请填写调整备注'
    return
  }
  submitting.value = true
  try {
    const result = await adjustPartStock(adjustPart.value.id, {
      changeType: adjustForm.changeType,
      quantity: adjustForm.quantity,
      remark: adjustForm.remark.trim()
    })
    ElMessage.success(`库存调整成功，当前库存 ${result.stockQtyAfter}`)
    adjustVisible.value = false
    await loadData()
  } catch (error) {
    // 失败保留弹窗与已填内容，展示后端 message（库存不足等）
    adjustError.value = error instanceof Error ? error.message : '库存调整失败'
  } finally {
    submitting.value = false
  }
}

// ---------- 流水 ----------
const logsVisible = ref(false)
const logsLoading = ref(false)
const logsPart = ref<Part | null>(null)
const logs = ref<StockLogItem[]>([])
const logsTotal = ref(0)
const logsQuery = reactive({ pageNum: 1, pageSize: 10 })

function logTagType(type: string): 'success' | 'warning' | 'danger' | 'info' {
  if (type === 'IN') return 'success'
  if (type === 'OUT') return 'danger'
  if (type === 'ADJUST') return 'warning'
  return 'info'
}

function openLogs(row: Part) {
  logsPart.value = row
  logsQuery.pageNum = 1
  logsVisible.value = true
  loadLogs()
}

async function loadLogs() {
  if (!logsPart.value) return
  logsLoading.value = true
  try {
    const page = await fetchPartLogs(logsPart.value.id, logsQuery.pageNum, logsQuery.pageSize)
    logs.value = page.list
    logsTotal.value = page.total
  } catch {
    logs.value = []
  } finally {
    logsLoading.value = false
  }
}

onMounted(loadData)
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

.low-stock {
  color: #e6a23c;
  font-weight: 600;
}

.stock-tag {
  margin-left: 4px;
}

.muted {
  color: #909399;
  font-size: 12px;
}

.form-tip {
  margin-left: 8px;
}

.form-error {
  margin-left: 90px;
  color: #f56c6c;
  font-size: 12px;
}
</style>
