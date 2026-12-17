<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="placeholder-header">
          <span class="placeholder-title">{{ pageTitle }}</span>
          <el-tag size="small" type="info">里程碑占位页</el-tag>
        </div>
      </template>
      <el-empty :description="`「${pageTitle}」业务功能将在后续里程碑接入`" :image-size="110">
        <template #extra>
          <el-button type="primary" plain @click="router.push('/dashboard')">返回工作台</el-button>
        </template>
      </el-empty>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="M0 已完成工程骨架、通用层、JWT 鉴权拦截、角色权限校验与前端登录/布局骨架。本页面的路由与角色可见性已生效，页面内容按开发任务拆分在 M1 及之后实现。"
      />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const route = useRoute()
const router = useRouter()

const pageTitle = computed(() => (typeof route.meta.title === 'string' ? route.meta.title : '功能模块'))
</script>

<style scoped>
.placeholder-header {
  display: flex;
  align-items: center;
  gap: 10px;
}

.placeholder-title {
  font-size: 16px;
  font-weight: 600;
}
</style>
