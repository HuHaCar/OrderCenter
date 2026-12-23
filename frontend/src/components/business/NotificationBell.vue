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

function openNotifications() {
  void router.push('/notifications')
}

onMounted(() => {
  // 首次进入后台只请求一次未读数，后续由 WebSocket 推送更新
  void notificationStore.refreshUnreadCount()
  notificationStore.connectWebSocket()
})

onBeforeUnmount(() => {
  // 退出登录或离开后台时断开连接
  notificationStore.disconnectWebSocket()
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
