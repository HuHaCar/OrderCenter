<template>
  <div class="message-detail-page">
    <div class="message-detail__toolbar">
      <a-button type="text" class="message-detail__back" @click="backToList">
        <template #icon><ArrowLeftOutlined /></template>
        返回消息列表
      </a-button>
    </div>

    <section class="message-detail-card">
      <a-spin :spinning="loading">
        <a-alert
          v-if="errorMessage"
          type="error"
          show-icon
          :message="errorMessage"
        />

        <template v-else-if="detail">
          <div class="message-detail-card__eyebrow">SYSTEM MESSAGE</div>
          <h1>{{ detail.title }}</h1>
          <div class="message-detail-card__meta">
            {{ formatDateTime(detail.createdAt) }}
          </div>
          <div class="message-detail-card__content">
            {{ detail.content }}
          </div>
        </template>
      </a-spin>
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { message } from 'ant-design-vue'
import { ArrowLeftOutlined } from '@ant-design/icons-vue'
import { useRoute, useRouter } from 'vue-router'
import {
  getNotificationDetail,
  markNotificationRead,
} from '@/api/notification'
import { useNotificationStore } from '@/stores/notification'
import type { NotificationDetail } from '@/types/notification'
import { formatDateTime } from '@/utils/format'

const route = useRoute()
const router = useRouter()
const notificationStore = useNotificationStore()
const loading = ref(false)
const errorMessage = ref('')
const detail = ref<NotificationDetail | null>(null)

async function loadDetail() {
  const id = Number(route.params.id)
  if (!Number.isInteger(id) || id <= 0) {
    errorMessage.value = '消息不存在'
    return
  }

  loading.value = true
  errorMessage.value = ''
  try {
    const result = await getNotificationDetail(id)
    detail.value = result

    if (!result.read) {
      const updated = await markNotificationRead(id)
      detail.value = updated
      notificationStore.markOneRead()
    }
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '消息加载失败'
    message.error(errorMessage.value)
  } finally {
    loading.value = false
  }
}

function backToList() {
  void router.push('/notifications')
}

onMounted(() => {
  void loadDetail()
})
</script>

<style scoped>
.message-detail-page {
  display: flex;
  flex-direction: column;
  min-height: calc(100vh - 104px);
  max-width: 1440px;
  margin: 0 auto;
  padding: 4px 4px 24px;
}

.message-detail__toolbar {
  flex: none;
  margin-bottom: 12px;
}

.message-detail__back {
  color: #66758a;
}

.message-detail-card {
  flex: 1;
  min-height: 280px;
  padding: 32px;
  border: 1px solid rgba(233, 237, 243, 0.9);
  border-radius: 16px;
  background: #fff;
  box-shadow: 0 10px 24px rgba(32, 51, 84, 0.06);
}

.message-detail-card__eyebrow {
  color: #98a3b3;
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.14em;
}

.message-detail-card h1 {
  margin: 10px 0 8px;
  color: #162033;
  font-size: 24px;
  font-weight: 700;
}

.message-detail-card__meta {
  color: #98a3b3;
  font-size: 12px;
}

.message-detail-card__content {
  margin-top: 28px;
  padding-top: 24px;
  border-top: 1px solid #eef2f7;
  color: #40506a;
  font-size: 14px;
  line-height: 1.9;
  white-space: pre-wrap;
  word-break: break-word;
}

@media (max-width: 760px) {
  .message-detail-page {
    min-height: calc(100vh - 104px);
  }

  .message-detail-card {
    padding: 22px 20px;
  }
}
</style>
