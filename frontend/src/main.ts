import { createApp } from 'vue'
import { createPinia } from 'pinia'
import Antd from 'ant-design-vue'
import { VxeLoading, VxeTooltip } from 'vxe-pc-ui'
import { VxeUI } from 'vxe-table'
import dayjs from 'dayjs'
import 'dayjs/locale/zh-cn'
import 'ant-design-vue/dist/reset.css'
import 'vxe-pc-ui/lib/style.css'
import 'vxe-table/lib/style.css'
import App from './App.vue'
import router from './router'
import './assets/styles/main.css'
import { setSessionExpiredHandler } from '@/auth/session'
import { useAuthStore } from '@/stores/auth'

async function cacheCurrentStyles() {
  if (!('caches' in window)) return
  const urls = Array.from(
    document.querySelectorAll<HTMLLinkElement>('link[rel="stylesheet"]'),
  )
    .map((link) => link.href)
    .filter((url) => url.startsWith(window.location.origin))
  if (!urls.length) return

  const cache = await caches.open('oc-css-v1')
  await Promise.all(
    urls.map(async (url) => {
      try {
        const response = await fetch(url)
        if (response.ok) {
          await cache.put(url, response)
        }
      } catch {
        // 首次在线加载时缓存失败不影响页面
      }
    }),
  )
}

if (import.meta.env.PROD && 'serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    void navigator.serviceWorker.register('/sw.js')
      .then(async () => {
        await navigator.serviceWorker.ready
        // 首次注册时，页面 CSS 可能已经先于 Service Worker 加载
        await cacheCurrentStyles()
      })
      .catch(() => {
        // 离线缓存不可用时不影响在线功能
      })
  })
}

dayjs.locale('zh-cn')

// vxe-table 的 tooltip/loading 不是 vxe-table 自带组件，需要注册到 VxeUI。
VxeUI.component(VxeTooltip)
VxeUI.component(VxeLoading)

const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)
app.use(Antd)

const authStore = useAuthStore(pinia)

setSessionExpiredHandler(() => {
  authStore.clear()

  if (router.currentRoute.value.path !== '/login') {
    void router.replace({
      path: '/login',
      query: { redirect: router.currentRoute.value.fullPath },
    })
  }
})

async function start() {
  await authStore.bootstrap()
  app.mount('#app')
}

void start()
