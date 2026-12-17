<template>
  <div class="page-container">
    <PageHeader title="用户管理" description="维护账号、角色、车间与启停状态">
      <el-button type="primary" :icon="Plus" @click="openCreate">新增用户</el-button>
    </PageHeader>

    <el-card shadow="never">
      <el-form :inline="true" :model="filters" class="filter-form" @submit.prevent>
        <el-form-item label="关键字">
          <el-input
            v-model="filters.keyword"
            placeholder="用户名 / 姓名"
            clearable
            style="width: 180px"
            @keyup.enter="onSearch"
          />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="filters.role" placeholder="全部" clearable style="width: 150px">
            <el-option v-for="opt in roleOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="车间">
          <el-select v-model="filters.deptId" placeholder="全部" clearable style="width: 150px">
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.status" placeholder="全部" clearable style="width: 110px">
            <el-option label="启用" :value="1" />
            <el-option label="停用" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button :icon="Refresh" @click="onReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column prop="username" label="用户名" min-width="110" />
        <el-table-column prop="realName" label="姓名" min-width="100" />
        <el-table-column prop="phone" label="手机号" min-width="130">
          <template #default="{ row }">{{ row.phone || '—' }}</template>
        </el-table-column>
        <el-table-column label="角色" min-width="130">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ row.roleLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="车间" min-width="110">
          <template #default="{ row }">{{ row.deptName || '—' }}</template>
        </el-table-column>
        <el-table-column label="生产主管" width="100" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.isSupervisor" size="small" type="warning">是</el-tag>
            <span v-else class="muted">否</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <StatusTag :tone="row.status === 1 ? 'success' : 'neutral'" :value="row.status === 1 ? '启用' : '停用'" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row as UserInfo)">编辑</el-button>
            <el-button link type="primary" size="small" @click="onResetPassword(row as UserInfo)">重置密码</el-button>
            <el-button
              link
              :type="row.status === 1 ? 'warning' : 'success'"
              size="small"
              @click="onToggleStatus(row as UserInfo)"
            >
              {{ row.status === 1 ? '停用' : '启用' }}
            </el-button>
            <el-button link type="danger" size="small" @click="onDelete(row as UserInfo)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="暂无符合条件的用户" :image-size="80" />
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
          @current-change="loadUsers"
          @size-change="onSizeChange"
        />
      </div>
    </el-card>

    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'create' ? '新增用户' : '编辑用户'"
      width="540px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="90px">
        <el-form-item label="用户名" prop="username">
          <el-input
            v-model="form.username"
            :disabled="dialogMode === 'edit'"
            placeholder="2~32 位字母、数字或下划线"
            maxlength="32"
          />
        </el-form-item>
        <el-form-item label="姓名" prop="realName">
          <el-input v-model="form.realName" maxlength="32" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="form.phone" maxlength="20" />
        </el-form-item>
        <el-form-item label="角色" prop="role">
          <el-select v-model="form.role" style="width: 100%" @change="onRoleChange">
            <el-option v-for="opt in roleOptions" :key="opt.value" :label="opt.label" :value="opt.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="所属车间" prop="deptId">
          <el-select
            v-model="form.deptId"
            clearable
            placeholder="管理员/设备管理员可不选"
            style="width: 100%"
          >
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.name" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.role === 'OPERATOR'" label="生产主管">
          <el-switch v-model="form.isSupervisor" />
          <span class="form-tip">开启后可确认/驳回本车间工单</span>
        </el-form-item>
        <el-form-item v-if="dialogMode === 'create'" label="初始密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="不填默认 123456"
            maxlength="32"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="onSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusTag from '@/components/StatusTag.vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  createUser,
  deleteUser,
  listDepartments,
  pageUsers,
  resetUserPassword,
  updateUser,
  updateUserStatus
} from '@/api/system'
import { useMetaStore } from '@/stores/meta'
import type { Department, Role, UserInfo, UserPayload, UserQuery } from '@/types'

const metaStore = useMetaStore()
const roleOptions = computed(() => metaStore.options('role'))
const departments = ref<Department[]>([])
const loading = ref(false)
const rows = ref<UserInfo[]>([])
const total = ref(0)
const query = reactive({ pageNum: 1, pageSize: 10 })
const filters = reactive({
  keyword: '',
  role: '' as Role | '',
  deptId: null as number | null,
  status: '' as number | ''
})

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({
  id: 0,
  username: '',
  realName: '',
  phone: '',
  role: 'OPERATOR' as Role,
  deptId: null as number | null,
  isSupervisor: false,
  password: ''
})

function validateDept(_rule: unknown, value: number | null, callback: (error?: Error) => void) {
  if ((form.role === 'TECHNICIAN' || form.role === 'OPERATOR') && (value === null || value === undefined)) {
    callback(new Error('请选择所属车间'))
    return
  }
  callback()
}

function validatePassword(_rule: unknown, value: string, callback: (error?: Error) => void) {
  if (dialogMode.value === 'edit') {
    callback()
    return
  }
  if (value && (value.length < 6 || value.length > 32)) {
    callback(new Error('密码长度需为 6~32 位'))
    return
  }
  callback()
}

const formRules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{2,32}$/, message: '用户名需为 2~32 位字母、数字或下划线', trigger: 'blur' }
  ],
  realName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
  deptId: [{ validator: validateDept, trigger: 'change' }],
  password: [{ validator: validatePassword, trigger: 'blur' }]
}

function buildParams(): UserQuery {
  return {
    pageNum: query.pageNum,
    pageSize: query.pageSize,
    keyword: filters.keyword.trim() || undefined,
    role: filters.role || '',
    deptId: filters.deptId ?? null,
    status: filters.status === '' || filters.status == null ? '' : Number(filters.status)
  }
}

async function loadUsers() {
  loading.value = true
  try {
    const page = await pageUsers(buildParams())
    rows.value = page.list
    total.value = page.total
  } catch {
    // 错误提示由 axios 响应拦截器统一处理
  } finally {
    loading.value = false
  }
}

function onSearch() {
  query.pageNum = 1
  loadUsers()
}

function onReset() {
  filters.keyword = ''
  filters.role = ''
  filters.deptId = null
  filters.status = ''
  query.pageNum = 1
  loadUsers()
}

function onSizeChange() {
  query.pageNum = 1
  loadUsers()
}

function resetForm() {
  form.id = 0
  form.username = ''
  form.realName = ''
  form.phone = ''
  form.role = 'OPERATOR'
  form.deptId = null
  form.isSupervisor = false
  form.password = ''
}

function openCreate() {
  dialogMode.value = 'create'
  resetForm()
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: UserInfo) {
  dialogMode.value = 'edit'
  form.id = row.id
  form.username = row.username
  form.realName = row.realName
  form.phone = row.phone ?? ''
  form.role = row.role
  form.deptId = row.deptId
  form.isSupervisor = row.isSupervisor
  form.password = ''
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function onRoleChange() {
  if (form.role !== 'OPERATOR') {
    form.isSupervisor = false
  }
}

async function onSubmit() {
  if (!formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  submitting.value = true
  try {
    const payload: UserPayload = {
      realName: form.realName.trim(),
      phone: form.phone.trim(),
      role: form.role,
      deptId: form.deptId ?? null,
      isSupervisor: form.role === 'OPERATOR' && form.isSupervisor
    }
    if (dialogMode.value === 'create') {
      payload.username = form.username.trim()
      if (form.password) {
        payload.password = form.password
      }
      await createUser(payload)
      ElMessage.success('用户创建成功')
    } else {
      await updateUser(form.id, payload)
      ElMessage.success('用户信息已更新')
    }
    dialogVisible.value = false
    await loadUsers()
  } catch {
    // 保留弹窗与已填内容，错误提示由拦截器统一处理
  } finally {
    submitting.value = false
  }
}

async function onResetPassword(row: UserInfo) {
  try {
    await ElMessageBox.confirm(`确认将用户「${row.realName}」的密码重置为 123456 吗？`, '重置密码', {
      confirmButtonText: '确认重置',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await resetUserPassword(row.id)
    ElMessage.success('密码已重置为 123456')
  } catch {
    // 拦截器已提示
  }
}

async function onToggleStatus(row: UserInfo) {
  const nextStatus = row.status === 1 ? 0 : 1
  const action = nextStatus === 0 ? '停用' : '启用'
  try {
    await ElMessageBox.confirm(`确认${action}用户「${row.realName}」吗？`, `${action}用户`, {
      confirmButtonText: `确认${action}`,
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await updateUserStatus(row.id, nextStatus)
    ElMessage.success(`已${action}用户「${row.realName}」`)
    await loadUsers()
  } catch {
    // 拦截器已提示
  }
}

async function onDelete(row: UserInfo) {
  try {
    await ElMessageBox.confirm(`确认删除用户「${row.realName}（${row.username}）」吗？删除后将无法登录。`, '删除用户', {
      confirmButtonText: '确认删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await deleteUser(row.id)
    ElMessage.success('用户已删除')
    await loadUsers()
  } catch {
    // 有活动工单等保护提示由拦截器弹出
  }
}

onMounted(async () => {
  try {
    const [deptList] = await Promise.all([listDepartments(), metaStore.loadEnums()])
    departments.value = deptList
  } catch {
    // 拦截器已提示
  }
  await loadUsers()
})
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-title {
  font-size: 16px;
  font-weight: 600;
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
  color: var(--ems-text-muted);
}

.form-tip {
  margin-left: 10px;
  color: var(--ems-text-muted);
  font-size: 12px;
}
</style>
