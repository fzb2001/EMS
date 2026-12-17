<template>
  <div class="h5-page">
    <div class="h5-header">
      <div class="h5-header-side" />
      <div class="h5-header-title">设备报修登录</div>
      <div class="h5-header-side right" />
    </div>

    <div class="h5-card login-card">
      <div class="login-brand">
        <div class="brand-logo">EMS</div>
        <div class="brand-title">设备维修管理系统 · 扫码报修</div>
      </div>

      <form @submit.prevent="onSubmit">
        <div class="h5-form-item">
          <label class="h5-label">用户名</label>
          <el-input v-model="form.username" size="large" placeholder="请输入用户名" clearable />
        </div>
        <div class="h5-form-item">
          <label class="h5-label">密码</label>
          <el-input
            v-model="form.password"
            size="large"
            type="password"
            show-password
            placeholder="请输入密码"
            @keyup.enter="onSubmit"
          />
        </div>
        <div v-if="errorMessage" class="login-error">{{ errorMessage }}</div>
        <button class="h5-button" type="submit" :disabled="loading">
          {{ loading ? '登录中...' : '登录' }}
        </button>
      </form>

      <div class="demo-title">演示账号（点击填入，密码统一 {{ DEMO_PASSWORD }}）</div>
      <div class="demo-accounts">
        <button
          v-for="account in demoAccounts"
          :key="account.username"
          type="button"
          class="demo-chip"
          @click="fillAccount(account)"
        >
          {{ account.realName }}<span class="demo-username">（{{ account.username }}）</span>
        </button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { DEMO_ACCOUNTS, DEMO_PASSWORD, type DemoAccount } from '@/config/demoAccounts'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const errorMessage = ref('')
const demoAccounts = DEMO_ACCOUNTS
const form = reactive({
  username: '',
  password: ''
})

function fillAccount(account: DemoAccount) {
  form.username = account.username
  form.password = account.password
  errorMessage.value = ''
}

function resolveRedirect(): string {
  const redirect = route.query.redirect
  if (typeof redirect === 'string' && redirect.startsWith('/h5') && !redirect.startsWith('//')) {
    return redirect
  }
  return '/h5/my'
}

async function onSubmit() {
  if (!form.username.trim()) {
    errorMessage.value = '请输入用户名'
    return
  }
  if (!form.password) {
    errorMessage.value = '请输入密码'
    return
  }
  loading.value = true
  errorMessage.value = ''
  try {
    await auth.login({ username: form.username.trim(), password: form.password })
    ElMessage.success(`欢迎回来，${auth.user?.realName ?? form.username}`)
    await router.replace(resolveRedirect())
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '登录失败，请稍后重试'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-card {
  margin-top: 28px;
  padding: 20px 16px;
}

.login-brand {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  margin-bottom: 20px;
}

.brand-logo {
  width: 52px;
  height: 52px;
  border-radius: 12px;
  background-color: #409eff;
  color: #fff;
  font-weight: 700;
  font-size: 16px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand-title {
  font-size: 15px;
  font-weight: 600;
  color: #303133;
}

.login-error {
  color: #f56c6c;
  font-size: 13px;
  margin-bottom: 10px;
}

.demo-title {
  margin-top: 20px;
  font-size: 12px;
  color: #909399;
}

.demo-accounts {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.demo-chip {
  border: 1px solid #dcdfe6;
  background-color: #fff;
  border-radius: 16px;
  padding: 6px 12px;
  font-size: 12px;
  color: #606266;
  cursor: pointer;
}

.demo-chip:active {
  border-color: #409eff;
  color: #409eff;
}

.demo-username {
  color: #909399;
}
</style>
