<template>
  <div class="page-container schedule-page">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <div>
            <span class="card-title">值班排班</span>
            <span class="card-sub">
              {{ canEdit ? '维护每日值班技术员，当日值班者参与自动派工' : '只读查看（仅设备管理员可维护）' }}
            </span>
          </div>
          <div class="header-right">
            <el-tag type="success" effect="plain" class="today-duty-tag">
              今日值班：{{ todayDutyText }}
            </el-tag>
            <el-button v-if="canEdit" :icon="CopyDocument" @click="openCopy">按周复制</el-button>
            <el-button v-if="canEdit" type="primary" :icon="Plus" @click="openCreate()">批量排班</el-button>
          </div>
        </div>
      </template>

      <div class="week-toolbar">
        <el-button :icon="ArrowLeft" @click="shiftWeek(-1)">上一周</el-button>
        <span class="week-range">{{ weekStart }} ~ {{ addDays(weekStart, 6) }}</span>
        <el-button @click="shiftWeek(1)">下一周<el-icon class="el-icon--right"><ArrowRight /></el-icon></el-button>
        <el-button link type="primary" @click="goCurrentWeek">回到本周</el-button>
      </div>

      <div v-loading="loading" class="week-grid">
        <div
          v-for="day in weekDays"
          :key="day.date"
          class="day-column"
          :class="{ 'is-today': day.isToday, 'is-past': day.isPast }"
        >
          <div class="day-header">
            <span class="weekday">{{ day.weekdayLabel }}</span>
            <span class="month-day">{{ day.monthDay }}</span>
            <el-tag v-if="day.isToday" size="small" type="success" effect="dark">今日</el-tag>
          </div>
          <div class="duty-list">
            <template v-if="dutyMap[day.date]?.length">
              <el-tag
                v-for="item in dutyMap[day.date]"
                :key="item.id"
                class="duty-item"
                type="info"
                effect="plain"
                :closable="canEdit && !day.isPast"
                @close="onDelete(item, day)"
              >
                {{ item.technicianName || `技术员#${item.technicianId}` }}
              </el-tag>
            </template>
            <div v-else class="empty-text">{{ day.isPast ? '无排班记录' : '暂无值班人员' }}</div>
          </div>
          <el-button
            v-if="canEdit && !day.isPast"
            class="add-button"
            text
            type="primary"
            :icon="Plus"
            @click="openCreate(day.date)"
          >
            添加
          </el-button>
          <div v-else-if="day.isPast" class="readonly-tip">过去日期只读</div>
        </div>
      </div>
    </el-card>

    <el-dialog v-model="createVisible" :title="`排班 · ${createForm.dutyDate}`" width="460px">
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="值班日期" required>
          <el-date-picker
            v-model="createForm.dutyDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选择日期"
            :disabled-date="disablePastDate"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="值班技术员" required>
          <el-select v-model="createForm.technicianIds" multiple placeholder="选择启用状态的维修技术员" style="width: 100%">
            <el-option
              v-for="tech in technicians"
              :key="tech.id"
              :label="`${tech.realName}（${tech.username}）`"
              :value="tech.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" maxlength="255" placeholder="可选" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="copyVisible" title="按周复制排班" width="480px">
      <el-form label-width="110px" @submit.prevent>
        <el-form-item label="从周起始日" required>
          <el-date-picker
            v-model="copyForm.fromWeekStart"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选择源周周一"
            :disabled-date="disableNotMonday"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="复制到周起始日" required>
          <el-date-picker
            v-model="copyForm.toWeekStart"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="选择目标周周一"
            :disabled-date="disableNotMonday"
            style="width: 100%"
          />
        </el-form-item>
        <el-alert
          type="info"
          :closable="false"
          show-icon
          title="目标周已存在的排班记录与过去日期会自动跳过，仅复制缺失的记录。"
        />
      </el-form>
      <template #footer>
        <el-button @click="copyVisible = false">取消</el-button>
        <el-button type="primary" :loading="copying" @click="submitCopy">确认复制</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, ArrowRight, CopyDocument, Plus } from '@element-plus/icons-vue'
import { fetchTechnicians } from '@/api/system'
import {
  copySchedules,
  createSchedules,
  deleteSchedule,
  fetchSchedules,
  fetchTodaySchedule
} from '@/api/schedule'
import { useAuthStore } from '@/stores/auth'
import { addDays, buildWeekDays, mondayOf, todayString } from '@/utils/schedule'
import type { ScheduleItem, UserOption } from '@/types'

const auth = useAuthStore()
const canEdit = computed(() => auth.role === 'EQUIP_MANAGER')

const weekStart = ref(mondayOf(todayString()))
const weekDays = computed(() => buildWeekDays(weekStart.value))
const loading = ref(false)
const items = ref<ScheduleItem[]>([])
const todayDuty = ref<ScheduleItem[]>([])
const technicians = ref<UserOption[]>([])

const dutyMap = computed<Record<string, ScheduleItem[]>>(() => {
  const map: Record<string, ScheduleItem[]> = {}
  for (const item of items.value) {
    if (!map[item.dutyDate]) {
      map[item.dutyDate] = []
    }
    map[item.dutyDate].push(item)
  }
  return map
})

const todayDutyText = computed(() => {
  if (todayDuty.value.length === 0) {
    return '暂无值班人员'
  }
  return todayDuty.value.map((item) => item.technicianName || `#${item.technicianId}`).join('、')
})

function disablePastDate(date: Date): boolean {
  const str = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(
    date.getDate()
  ).padStart(2, '0')}`
  return str < todayString()
}

function disableNotMonday(date: Date): boolean {
  return date.getDay() !== 1
}

async function loadData() {
  loading.value = true
  try {
    const start = weekStart.value
    items.value = await fetchSchedules(start, addDays(start, 6))
  } catch {
    // 拦截器已提示
  } finally {
    loading.value = false
  }
}

async function loadToday() {
  try {
    todayDuty.value = await fetchTodaySchedule()
  } catch {
    todayDuty.value = []
  }
}

async function loadTechnicians() {
  try {
    technicians.value = await fetchTechnicians()
  } catch {
    technicians.value = []
  }
}

function shiftWeek(offset: number) {
  weekStart.value = addDays(weekStart.value, offset * 7)
  loadData()
}

function goCurrentWeek() {
  weekStart.value = mondayOf(todayString())
  loadData()
  loadToday()
}

// ---------- 新增排班 ----------
const createVisible = ref(false)
const submitting = ref(false)
const createForm = reactive({
  dutyDate: todayString(),
  technicianIds: [] as number[],
  remark: ''
})

function openCreate(date?: string) {
  createForm.dutyDate = date || todayString()
  createForm.technicianIds = []
  createForm.remark = ''
  createVisible.value = true
}

async function submitCreate() {
  if (!createForm.dutyDate) {
    ElMessage.warning('请选择值班日期')
    return
  }
  if (createForm.technicianIds.length === 0) {
    ElMessage.warning('请选择值班技术员')
    return
  }
  submitting.value = true
  try {
    await createSchedules({
      dutyDate: createForm.dutyDate,
      technicianIds: createForm.technicianIds,
      remark: createForm.remark.trim() || undefined
    })
    ElMessage.success('排班保存成功')
    createVisible.value = false
    await loadData()
    await loadToday()
  } catch {
    // 失败提示由拦截器展示（如重复排班含姓名），保留弹窗与已填内容
  } finally {
    submitting.value = false
  }
}

async function onDelete(item: ScheduleItem, day: { date: string; isToday: boolean }) {
  try {
    await ElMessageBox.confirm(
      `确定删除 ${day.date} ${item.technicianName || ''} 的值班安排吗？`,
      '删除排班',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteSchedule(item.id)
    ElMessage.success('已删除排班')
    await loadData()
    await loadToday()
  } catch {
    // 拦截器已提示
  }
}

// ---------- 按周复制 ----------
const copyVisible = ref(false)
const copying = ref(false)
const copyForm = reactive({
  fromWeekStart: weekStart.value,
  toWeekStart: addDays(weekStart.value, 7)
})

function openCopy() {
  copyForm.fromWeekStart = weekStart.value
  copyForm.toWeekStart = addDays(weekStart.value, 7)
  copyVisible.value = true
}

async function submitCopy() {
  if (!copyForm.fromWeekStart || !copyForm.toWeekStart) {
    ElMessage.warning('请选择源周与目标周起始日')
    return
  }
  copying.value = true
  try {
    const result = await copySchedules({
      fromWeekStart: copyForm.fromWeekStart,
      toWeekStart: copyForm.toWeekStart
    })
    ElMessage.success(`已复制 ${result.inserted} 条，跳过 ${result.skipped} 条`)
    copyVisible.value = false
    await loadData()
    await loadToday()
  } catch {
    // 拦截器已提示
  } finally {
    copying.value = false
  }
}

onMounted(() => {
  loadData()
  loadToday()
  loadTechnicians()
})
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.card-title {
  font-size: 16px;
  font-weight: 600;
}

.card-sub {
  margin-left: 10px;
  color: #909399;
  font-size: 12px;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.today-duty-tag {
  font-weight: 500;
}

.week-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.week-range {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.week-grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 10px;
}

.day-column {
  min-height: 260px;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  background-color: #fff;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.day-column.is-today {
  border-color: #67c23a;
  box-shadow: 0 0 0 1px rgba(103, 194, 58, 0.25);
}

.day-column.is-past {
  background-color: #f5f7fa;
  color: #c0c4cc;
}

.day-header {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 10px 12px;
  border-bottom: 1px solid #ebeef5;
  background-color: #fafafa;
}

.day-column.is-today .day-header {
  background-color: #f0f9eb;
}

.weekday {
  font-weight: 600;
}

.month-day {
  color: #909399;
  font-size: 12px;
}

.duty-list {
  flex: 1;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-start;
}

.duty-item {
  max-width: 100%;
}

.empty-text {
  color: #c0c4cc;
  font-size: 12px;
}

.add-button {
  margin: 0 12px 10px;
  align-self: flex-start;
}

.readonly-tip {
  padding: 0 12px 10px;
  font-size: 12px;
  color: #c0c4cc;
}
</style>
