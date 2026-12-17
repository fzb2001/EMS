<template>
  <div class="login-page">
    <section class="login-brand">
      <div class="brand-badge">EMS</div>
      <h1 class="brand-heading">设备维修管理系统</h1>
      <p class="brand-desc">设备台账 · 扫码报修 · 自动派工 · 维修执行 · 确认闭环 · 数据统计</p>
      <ul class="brand-points">
        <li>一设备一活动工单，设备锁硬约束</li>
        <li>负载优先 + 并列轮询的自动派工</li>
        <li>三级位置、设备二维码与全流程时间线</li>
      </ul>
      <div class="brand-foot">独立制造工厂 · 设备全生命周期管理</div>
    </section>

    <section class="login-panel">
      <div class="login-card">
        <h2 class="login-title">账号登录</h2>
        <p class="login-subtitle">欢迎使用 EMS 设备维修管理系统</p>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          size="large"
          @keyup.enter="onSubmit"
        >
          <el-form-item label="用户名" prop="username">
            <el-input
              v-model="form.username"
              placeholder="请输入用户名"
              clearable
              autocomplete="username"
            >
              <template #prefix>
                <el-icon><User /></el-icon>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              placeholder="请输入密码"
              show-password
              autocomplete="current-password"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item>
            <el-button
              type="primary"
              class="login-button"
              :loading="loading"
              native-type="button"
              @click="onSubmit"
            >
              {{ loading ? '登录中...' : '登 录' }}
            </el-button>
          </el-form-item>
        </el-form>

        <el-alert
          v-if="errorMessage"
          :title="errorMessage"
          type="error"
          :closable="false"
          show-icon
          class="login-error"
        />

        <el-divider content-position="center" class="demo-divider">
          演示账号（密码 123456）
        </el-divider>
        <div class="demo-accounts">
          <button
            v-for="account in demoAccounts"
            :key="account.username"
            type="button"
            class="demo-account"
            :class="{ active: form.username === account.username }"
            @click="fillAccount(account)"
          >
            <span class="demo-username">{{ account.username }}</span>
            <span class="demo-realname">{{ account.realName }}</span>
            <span class="demo-role">
              {{ account.roleLabel }}
              <template v-if="account.isSupervisor">（主管）</template>
              <template v-if="account.deptName"> · {{ account.deptName }}</template>
            </span>
          </button>
        </div>
        <p class="login-hint">演示账号密码统一 123456，登录由后端 POST /api/auth/login 校验（BCrypt），停用账号无法登录。</p>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { Lock, User } from '@element-plus/icons-vue'
import { DEMO_ACCOUNTS, type DemoAccount } from '@/config/demoAccounts'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const formRef = ref<FormInstance>()
const loading = ref(false)
const errorMessage = ref('')
const demoAccounts = DEMO_ACCOUNTS

const form = reactive({
  username: '',
  password: ''
})

const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}

function fillAccount(account: DemoAccount) {
  form.username = account.username
  form.password = account.password
  errorMessage.value = ''
  formRef.value?.clearValidate()
}

function resolveRedirect(): string {
  const redirect = route.query.redirect
  if (typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//')) {
    return redirect
  }
  return '/dashboard'
}

async function onSubmit() {
  if (!formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  loading.value = true
  errorMessage.value = ''
  try {
    await auth.login({ username: form.username.trim(), password: form.password })
    ElMessage.success(`欢迎回来，${auth.user?.realName ?? form.username}`)
    await router.replace(resolveRedirect())
  } catch (error) {
    // 非 401 错误由 axios 响应拦截器统一 ElMessage 提示；401 由未授权处理器提示
    errorMessage.value = error instanceof Error ? error.message : '登录失败，请稍后重试'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  display: flex;
  min-height: 100vh;
  background: var(--ems-bg);
}

.login-brand {
  flex: 1 1 48%;
  padding: 72px 64px;
  color: var(--ems-text-inverse);
  background: linear-gradient(145deg, var(--ems-nav-sub-bg) 0%, var(--ems-nav-bg) 60%, var(--ems-primary-active) 100%);
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.brand-badge {
  width: 56px;
  height: 56px;
  border-radius: var(--ems-radius-lg);
  background: var(--ems-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
  font-size: 20px;
  letter-spacing: 1px;
  margin-bottom: 28px;
}

.brand-heading {
  margin: 0 0 14px;
  font-size: 36px;
  font-weight: 600;
  letter-spacing: 1px;
}

.brand-desc {
  margin: 0 0 32px;
  font-size: 15px;
  color: rgba(255, 255, 255, 0.78);
  line-height: 1.8;
}

.brand-points {
  margin: 0;
  padding-left: 18px;
  line-height: 2.2;
  color: rgba(255, 255, 255, 0.85);
  font-size: 14px;
}

.brand-foot {
  margin-top: 56px;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.45);
}

.login-panel {
  flex: 1 1 52%;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 32px;
}

.login-card {
  width: 100%;
  max-width: 480px;
  background: var(--ems-surface);
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-lg);
  padding: 36px 36px 28px;
  box-shadow: var(--ems-shadow-pop);
}

.login-title {
  margin: 0;
  font-size: var(--ems-text-2xl);
  font-weight: 600;
  color: var(--ems-text);
}

.login-subtitle {
  margin: 8px 0 24px;
  color: var(--ems-text-muted);
  font-size: var(--ems-text-sm);
}

.login-button {
  width: 100%;
}

.login-error {
  margin-bottom: 12px;
}

.demo-divider {
  margin: 22px 0 14px;
}

.demo-divider :deep(.el-divider__text) {
  font-size: var(--ems-text-xs);
  color: var(--ems-text-muted);
  white-space: nowrap;
}

.demo-accounts {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.demo-account {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 6px;
  padding: 8px 10px;
  border: 1px solid var(--ems-border);
  border-radius: var(--ems-radius-sm);
  background: var(--ems-surface);
  cursor: pointer;
  text-align: left;
  transition: all var(--ems-transition);
  font-family: inherit;
}

.demo-account:hover {
  border-color: var(--ems-primary);
  background: var(--ems-primary-soft);
}

.demo-account.active {
  border-color: var(--ems-primary);
  box-shadow: 0 0 0 2px var(--ems-primary-border);
}

.demo-username {
  font-weight: 600;
  color: var(--ems-text);
  font-size: var(--ems-text-sm);
}

.demo-realname {
  color: var(--ems-text-secondary);
  font-size: var(--ems-text-xs);
}

.demo-role {
  width: 100%;
  color: var(--ems-text-muted);
  font-size: 11px;
}

.login-hint {
  margin: 14px 0 0;
  color: var(--ems-text-muted);
  font-size: var(--ems-text-xs);
  line-height: 1.6;
}

@media (max-width: 960px) {
  .login-brand {
    display: none;
  }

  .login-panel {
    flex: 1 1 100%;
  }
}
</style>
