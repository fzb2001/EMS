<template>
  <div class="page-container">
    <el-card shadow="never" class="profile-card">
      <template #header>
        <span class="profile-title">个人信息</span>
      </template>
      <el-descriptions :column="2" border>
        <el-descriptions-item label="姓名">{{ auth.user?.realName }}</el-descriptions-item>
        <el-descriptions-item label="用户名">{{ auth.user?.username }}</el-descriptions-item>
        <el-descriptions-item label="角色">{{ auth.user?.roleLabel }}</el-descriptions-item>
        <el-descriptions-item label="生产主管">
          <el-tag v-if="auth.user?.isSupervisor" type="warning" size="small">是</el-tag>
          <span v-else>否</span>
        </el-descriptions-item>
        <el-descriptions-item label="所属车间">{{ auth.user?.deptName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="用户 ID">{{ auth.user?.id }}</el-descriptions-item>
      </el-descriptions>
      <el-alert
        class="profile-alert"
        type="info"
        :closable="false"
        show-icon
        title="修改密码功能将在 M1 接入 PUT /api/auth/password。"
      />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
</script>

<style scoped>
.profile-card {
  max-width: 820px;
}

.profile-title {
  font-size: 16px;
  font-weight: 600;
}

.profile-alert {
  margin-top: 16px;
}
</style>
