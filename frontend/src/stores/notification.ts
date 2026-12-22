import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getUnreadCount } from '@/api/notification'
import { getAccessToken } from '@/auth/session'
import { apiBaseUrl } from '@/config/env'
import type { NotificationSummary } from '@/types/notification'

interface NotificationSocketPayload {
  type?: string
  unreadCount?: number
  notificationId?: number
  notificationType?: string
  title?: string
  content?: string
  createdAt?: string
}

export const useNotificationStore = defineStore('notification', () => {
  const unreadCount = ref(0)
  // WebSocket 推送的新消息队列，供消息列表按顺序直接插入
  const pushedNotifications = ref<NotificationSummary[]>([])
  // 每次推送通知时递增，通知列表监听后更新页面
  const listVersion = ref(0)
  let loadingPromise: Promise<void> | null = null
  let socket: WebSocket | null = null
  let reconnectTimer: number | undefined
  let pingTimer: number | undefined
  let reconnectAttempts = 0
  let manuallyClosed = false

  /**
   * 首次进入后台时获取一次未读数，后续只由 WebSocket 推送更新。
   */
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

  function takePushedNotifications() {
    return pushedNotifications.value.splice(0)
  }

  function clearPushedNotifications() {
    pushedNotifications.value = []
  }

  /**
   * 根据 apiBaseUrl 生成 WebSocket 地址。
   * 浏览器原生 WebSocket 不能设置 Authorization 头，因此用 query 参数传 access token。
   */
  function buildWebSocketUrl(token: string) {
    const url = new URL(apiBaseUrl, window.location.origin)
    url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:'
    url.pathname = '/ws/notifications'
    url.search = ''
    url.searchParams.set('token', token)
    return url.toString()
  }

  function stopPing() {
    if (pingTimer) {
      window.clearInterval(pingTimer)
      pingTimer = undefined
    }
  }

  function startPing(ws: WebSocket) {
    stopPing()
    // 定时发送心跳，保持长连接
    pingTimer = window.setInterval(() => {
      if (ws.readyState === WebSocket.OPEN) {
        ws.send('ping')
      }
    }, 25_000)
  }

  function handlePayload(payload: NotificationSocketPayload) {
    if (typeof payload.unreadCount !== 'number') {
      return
    }
    unreadCount.value = payload.unreadCount

    if (payload.type !== 'NOTIFICATION') {
      return
    }

    if (
      typeof payload.notificationId === 'number'
      && typeof payload.title === 'string'
      && typeof payload.createdAt === 'string'
    ) {
      pushedNotifications.value.push({
        id: payload.notificationId,
        title: payload.title,
        read: false,
        createdAt: payload.createdAt,
      })
      listVersion.value += 1
    }
  }

  function scheduleReconnect() {
    if (manuallyClosed || reconnectTimer) return
    if (!getAccessToken()) return
    // 断线后指数退避重连，最长 30 秒
    const delay = Math.min(30_000, 1000 * 2 ** Math.min(reconnectAttempts, 5))
    reconnectAttempts += 1
    reconnectTimer = window.setTimeout(() => {
      reconnectTimer = undefined
      connectWebSocket()
    }, delay)
  }

  /**
   * 建立 WebSocket 连接；连接建立后由后端主动推送未读数快照。
   */
  function connectWebSocket() {
    if (typeof window === 'undefined' || !('WebSocket' in window)) return
    if (
      socket
      && (socket.readyState === WebSocket.OPEN
        || socket.readyState === WebSocket.CONNECTING)
    ) {
      return
    }

    const token = getAccessToken()
    if (!token) return

    manuallyClosed = false
    if (reconnectTimer) {
      window.clearTimeout(reconnectTimer)
      reconnectTimer = undefined
    }

    const ws = new WebSocket(buildWebSocketUrl(token))
    socket = ws

    ws.onopen = () => {
      reconnectAttempts = 0
      startPing(ws)
    }

    ws.onmessage = (event) => {
      if (typeof event.data !== 'string' || event.data === 'pong') {
        return
      }
      try {
        handlePayload(JSON.parse(event.data) as NotificationSocketPayload)
      } catch {
        // 非 JSON 消息忽略
      }
    }

    ws.onclose = () => {
      stopPing()
      if (socket === ws) {
        socket = null
      }
      scheduleReconnect()
    }

    ws.onerror = () => {
      if (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING) {
        ws.close()
      }
    }
  }

  function disconnectWebSocket() {
    manuallyClosed = true
    if (reconnectTimer) {
      window.clearTimeout(reconnectTimer)
      reconnectTimer = undefined
    }
    stopPing()
    if (socket) {
      const ws = socket
      socket = null
      ws.close()
    }
    reconnectAttempts = 0
  }

  return {
    unreadCount,
    listVersion,
    refreshUnreadCount,
    markOneRead,
    takePushedNotifications,
    clearPushedNotifications,
    connectWebSocket,
    disconnectWebSocket,
  }
})
