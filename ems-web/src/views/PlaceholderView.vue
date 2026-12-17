<template>
  <div class="page-container">
    <PageHeader :title="pageTitle" description="该模块的路由与角色可见性已生效，页面内容按里程碑逐步接入">
      <el-tag size="small" type="info" effect="plain">里程碑占位页</el-tag>
    </PageHeader>

    <el-card shadow="never" class="placeholder-card">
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
import PageHeader from '@/components/PageHeader.vue'

const route = useRoute()
const router = useRouter()

const pageTitle = computed(() => (typeof route.meta.title === 'string' ? route.meta.title : '功能模块'))
</script>

<style scoped>
.placeholder-card {
  min-height: 320px;
}
</style>
