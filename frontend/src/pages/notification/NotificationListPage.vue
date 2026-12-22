<template>
  <div class="message-page">
    <div class="message-page__header">
      <a-tabs
        v-model:activeKey="activeTab"
        class="message-tabs"
        @change="handleTabChange"
      >
        <a-tab-pane key="all" tab="全部" />
        <a-tab-pane key="unread" tab="未读" />
        <a-tab-pane key="read" tab="已读" />
      </a-tabs>
    </div>

    <div class="message-page__scroll">
      <a-spin :spinning="loading">
        <a-empty
          v-if="!loading && !messages.length"
          description="暂无消息"
        />

        <div v-else class="message-list">
          <button
            v-for="item in messages"
            :key="item.id"
            type="button"
            class="message-row"
            :class="{ 'message-row--read': item.read }"
            @click="openDetail(item.id)"
          >
            <span class="message-row__title">{{ item.title }}</span>
            <RightOutlined class="message-row__arrow" />
          </button>
        </div>
      </a-spin>
    </div>

    <div class="message-page__footer">
      <span class="message-page__count">共 {{ total }} 条消息</span>
      <a-pagination
        :current="page"
        :page-size="pageSize"
        :total="total"
        :page-size-options="['10', '20', '50']"
        show-size-changer
        @change="handlePageChange"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { RightOutlined } from '@ant-design/icons-vue'
import { useRouter } from 'vue-router'
import { getNotifications } from '@/api/notification'
import { useNotificationStore } from '@/stores/notification'
import type {
  NotificationSummary,
  NotificationTab,
} from '@/types/notification'

const router = useRouter()
const notificationStore = useNotificationStore()
const activeTab = ref<NotificationTab>('all')
const page = ref(1)
const pageSize = ref(10)
const total = ref(0)
const messages = ref<NotificationSummary[]>([])
const loading = ref(false)
let requestSeq = 0

async function loadMessages() {
  const seq = ++requestSeq
  loading.value = true
  try {
    const result = await getNotifications({
      tab: activeTab.value,
      page: page.value,
      size: pageSize.value,
    })
    if (seq !== requestSeq) return
    messages.value = result.records
    total.value = result.total
    // 列表已从后端拉到最新数据，清空期间可能堆积的 WebSocket 推送队列
    notificationStore.clearPushedNotifications()
  } catch (error) {
    if (seq !== requestSeq) return
    messages.value = []
    total.value = 0
    message.error(error instanceof Error ? error.message : '消息加载失败')
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function handleTabChange(key: string | number) {
  activeTab.value = key as NotificationTab
  page.value = 1
}

function handlePageChange(nextPage: number, nextSize: number) {
  if (nextSize !== pageSize.value) {
    pageSize.value = nextSize
    page.value = 1
    return
  }
  page.value = nextPage
}

function openDetail(id: number) {
  void router.push(`/notifications/${id}`)
}

// WebSocket 推送新消息时直接用推送数据更新列表，不再发 unread-count 请求
watch(
  () => notificationStore.listVersion,
  () => {
    const pushed = notificationStore.takePushedNotifications()
    if (!pushed.length) return
    if (activeTab.value === 'read') return

    total.value += pushed.length
    if (page.value !== 1) return

    const existingIds = new Set(messages.value.map((item) => item.id))
    const fresh = pushed.filter((item) => !existingIds.has(item.id))
    if (!fresh.length) return
    messages.value = [...fresh, ...messages.value].slice(0, pageSize.value)
  },
)

watch(
  [activeTab, page, pageSize],
  () => {
    void loadMessages()
  },
  { immediate: true },
)
</script>

<style scoped>
.message-page {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 104px);
  max-width: 1440px;
  margin: 0 auto;
  overflow: hidden;
  padding: 4px 0 16px;
}

.message-page__header {
  flex: none;
  margin-bottom: 10px;
  padding: 0 4px;
}

.message-tabs :deep(.ant-tabs-nav) {
  margin-bottom: 0;
}

.message-tabs :deep(.ant-tabs-tab) {
  padding: 8px 4px 12px;
  color: #7c889b;
  font-size: 15px;
}

.message-tabs :deep(.ant-tabs-tab-active .ant-tabs-tab-btn) {
  color: #162033;
  font-weight: 700;
}

.message-page__scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 2px 4px 20px;
}

.message-list {
  padding: 2px 24px;
  border: 1px solid rgba(233, 237, 243, 0.9);
  border-radius: 16px;
  background: #fff;
  box-shadow: 0 10px 24px rgba(32, 51, 84, 0.06);
}

.message-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 16px;
  padding: 20px 4px;
  border: 0;
  border-bottom: 1px solid #eef2f7;
  background: transparent;
  color: #263247;
  text-align: left;
  cursor: pointer;
}

.message-row:last-child {
  border-bottom: 0;
}

.message-row:hover .message-row__title {
  color: #1677ff;
}

.message-row__title {
  overflow: hidden;
  font-size: 14px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
  transition: color 0.18s ease;
}

.message-row--read .message-row__title {
  color: #a3adba;
  font-weight: 400;
}

.message-row__arrow {
  flex: none;
  color: #c0c8d4;
  font-size: 12px;
}

.message-page__footer {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 4px 0;
  border-top: 1px solid rgba(233, 237, 243, 0.8);
}

.message-page__count {
  color: #7c889b;
  font-size: 12px;
}

@media (max-width: 760px) {
  .message-page {
    height: calc(100vh - 104px);
  }

  .message-list {
    padding-left: 14px;
    padding-right: 14px;
  }

  .message-page__footer {
    align-items: flex-end;
    flex-direction: column;
  }
}
</style>
