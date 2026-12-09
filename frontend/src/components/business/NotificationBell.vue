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
import { onBeforeUnmount, onMounted } from 'vue'
import { BellOutlined } from '@ant-design/icons-vue'
import { useRouter } from 'vue-router'
import { useNotificationStore } from '@/stores/notification'

const router = useRouter()
const notificationStore = useNotificationStore()
let timer: number | undefined

function openNotifications() {
  router.push('/notifications')
}

onMounted(() => {
  void notificationStore.refreshUnreadCount()
  timer = window.setInterval(() => {
    void notificationStore.refreshUnreadCount()
  }, 30_000)
})

onBeforeUnmount(() => {
  if (timer) {
    window.clearInterval(timer)
  }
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
