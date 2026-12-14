import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getUnreadCount } from '@/api/notification'

export const useNotificationStore = defineStore('notification', () => {
  const unreadCount = ref(0)
  let loadingPromise: Promise<void> | null = null

  async function refreshUnreadCount() {
    if (loadingPromise) return loadingPromise

    loadingPromise = getUnreadCount()
      .then((result) => {
        unreadCount.value = result.unreadCount
      })
      .catch(() => {
        // 通知接口失败不影响主页面使用
      })
      .finally(() => {
        loadingPromise = null
      })

    return loadingPromise
  }

  function markOneRead() {
    if (unreadCount.value > 0) {
      unreadCount.value -= 1
    }
  }

  return {
    unreadCount,
    refreshUnreadCount,
    markOneRead,
  }
})
