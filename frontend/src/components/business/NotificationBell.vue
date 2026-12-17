<template>
  <a-badge
    :count="notificationStore.unreadCount"
    :overflow-count="99"
    :offset="[-2, 4]"
  >
    <a-button
      type="text"
      class="notification-bell"
      title="系统消息"
      @click="openNotifications"
    >
      <BellOutlined />
    </a-button>
  </a-badge>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, watch } from 'vue'
import { BellOutlined } from '@ant-design/icons-vue'
import { useRoute, useRouter } from 'vue-router'
import { useNotificationStore } from '@/stores/notification'

const route = useRoute()
const router = useRouter()
const notificationStore = useNotificationStore()

function refreshUnread() {
  void notificationStore.refreshUnreadCount()
}

function handleVisibilityChange() {
  if (document.visibilityState === 'visible') {
    refreshUnread()
  }
}

function handleWindowFocus() {
  refreshUnread()
}

function openNotifications() {
  // 进入消息列表前先刷新一次未读数
  refreshUnread()
  void router.push('/notifications')
}

// 切换页面时重新获取未读数
watch(
  () => route.fullPath,
  () => {
    refreshUnread()
  },
)

onMounted(() => {
  // 按需刷新：首次进入页面获取一次未读数
  refreshUnread()
  window.addEventListener('focus', handleWindowFocus)
  document.addEventListener('visibilitychange', handleVisibilityChange)
})

onBeforeUnmount(() => {
  window.removeEventListener('focus', handleWindowFocus)
  document.removeEventListener('visibilitychange', handleVisibilityChange)
})
</script>

<style scoped>
.notification-bell {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: 10px;
  color: #5f6b7d;
  font-size: 18px;
}

.notification-bell:hover {
  background: #f1f5fb;
  color: #1677ff;
}
</style>
