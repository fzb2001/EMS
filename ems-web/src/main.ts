import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus, { ElMessage } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import 'element-plus/dist/index.css'
import './styles/tokens.css'
import './styles/index.css'
import './styles/h5.css'
import App from './App.vue'
import router from './router'
import { setUnauthorizedHandler } from './api/http'
import { useAuthStore } from './stores/auth'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)

for (const [name, component] of Object.entries(ElementPlusIconsVue)) {
  app.component(name, component)
}

const authStore = useAuthStore(pinia)

// 401 统一处理：清登录态并跳登录页（H5 跳 /h5/login），登录后回到原地址
setUnauthorizedHandler((message) => {
  authStore.clearSession()
  const current = router.currentRoute.value
  const isH5 = current.path.startsWith('/h5')
  const isLoginPage = current.path === '/login' || current.path === '/h5/login'
  if (!isLoginPage) {
    ElMessage.error('登录已过期，请重新登录')
    router.replace({ path: isH5 ? '/h5/login' : '/login', query: { redirect: current.fullPath } })
  } else if (message) {
    ElMessage.error(message)
  }
})

app.use(router)
app.use(ElementPlus, { locale: zhCn })
app.mount('#app')
