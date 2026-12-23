import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useNotificationStore } from '@/stores/notification'
import { FakeWebSocket } from '@/test/fakeWebSocket'

const mocks = vi.hoisted(() => ({
  env: { apiBaseUrl: 'http://localhost:8080/api' },
  token: null as string | null,
  getUnreadCount: vi.fn(),
}))

vi.mock('@/config/env', () => ({
  get apiBaseUrl() {
    return mocks.env.apiBaseUrl
  },
  environmentName: 'local',
}))

vi.mock('@/auth/session', () => ({
  getAccessToken: () => mocks.token,
}))

vi.mock('@/api/notification', () => ({
  getUnreadCount: mocks.getUnreadCount,
}))

/** 建立连接并模拟握手完成 */
function connect() {
  const store = useNotificationStore()
  store.connectWebSocket()
  return FakeWebSocket.latest()
}

describe('通知 store：未读数', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
  })

  it('首次加载时从接口获取未读数', async () => {
    mocks.getUnreadCount.mockResolvedValue({ unreadCount: 4 })
    const store = useNotificationStore()

    await store.refreshUnreadCount()

    expect(store.unreadCount).toBe(4)
  })

  it('接口失败时保持原未读数且不抛异常', async () => {
    mocks.getUnreadCount.mockRejectedValue(new Error('网络异常'))
    const store = useNotificationStore()
    store.unreadCount = 2

    await expect(store.refreshUnreadCount()).resolves.toBeUndefined()

    expect(store.unreadCount).toBe(2)
  })

  it('并发加载只请求一次接口', async () => {
    mocks.getUnreadCount.mockResolvedValue({ unreadCount: 1 })
    const store = useNotificationStore()

    await Promise.all([store.refreshUnreadCount(), store.refreshUnreadCount()])

    expect(mocks.getUnreadCount).toHaveBeenCalledTimes(1)
  })

  it('标记一条已读后未读数减 1', () => {
    const store = useNotificationStore()
    store.unreadCount = 3

    store.markOneRead()

    expect(store.unreadCount).toBe(2)
  })

  it('未读数为 0 时标记已读不会变成负数', () => {
    const store = useNotificationStore()

    store.markOneRead()

    expect(store.unreadCount).toBe(0)
  })
})

describe('通知 store：建立 WebSocket 连接', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.useFakeTimers()
    mocks.token = 'token-123'
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('通过 ws 协议连接 /ws/notifications，并用 token 参数携带 access token', () => {
    mocks.env.apiBaseUrl = 'http://localhost:8080/api'

    const ws = connect()
    const url = new URL(ws.url)

    expect(url.protocol).toBe('ws:')
    expect(url.host).toBe('localhost:8080')
    expect(url.pathname).toBe('/ws/notifications')
    expect(url.searchParams.get('token')).toBe('token-123')
  })

  it('接口地址为 https 时使用 wss 协议', () => {
    mocks.env.apiBaseUrl = 'https://api.example.com/api/'

    const url = new URL(connect().url)

    expect(url.protocol).toBe('wss:')
    expect(url.pathname).toBe('/ws/notifications')
  })

  it('没有 access token 时不建立连接', () => {
    mocks.token = null

    useNotificationStore().connectWebSocket()

    expect(FakeWebSocket.instances).toHaveLength(0)
  })

  it('连接已打开时不重复建立连接', () => {
    const ws = connect()
    ws.open()

    useNotificationStore().connectWebSocket()

    expect(FakeWebSocket.instances).toHaveLength(1)
  })

  it('连接正在建立时不重复建立连接', () => {
    connect()

    useNotificationStore().connectWebSocket()

    expect(FakeWebSocket.instances).toHaveLength(1)
  })

  it('收到未读数同步消息时只更新未读数', () => {
    const ws = connect()
    const store = useNotificationStore()

    ws.receive({ type: 'UNREAD_SYNC', unreadCount: 8 })

    expect(store.unreadCount).toBe(8)
    expect(store.listVersion).toBe(0)
    expect(store.takePushedNotifications()).toEqual([])
  })

  it('收到通知推送时更新未读数并把通知加入推送队列', () => {
    const ws = connect()
    const store = useNotificationStore()

    ws.receive({
      type: 'NOTIFICATION',
      unreadCount: 5,
      notificationId: 9001,
      notificationType: 'COUPON_EXPIRING_SOON',
      title: '优惠券 A001 即将过期',
      content: '现金券 A001（¥50） 将于 2026-12-31 18:00 过期',
      createdAt: '2026-12-22T10:30:00',
    })

    expect(store.unreadCount).toBe(5)
    expect(store.listVersion).toBe(1)
    expect(store.takePushedNotifications()).toEqual([
      { id: 9001, title: '优惠券 A001 即将过期', read: false, createdAt: '2026-12-22T10:30:00' },
    ])
  })

  it('通知缺少必填字段时只更新未读数', () => {
    const ws = connect()
    const store = useNotificationStore()

    ws.receive({ type: 'NOTIFICATION', unreadCount: 5, title: '缺少编号' })

    expect(store.unreadCount).toBe(5)
    expect(store.listVersion).toBe(0)
    expect(store.takePushedNotifications()).toEqual([])
  })

  it('未读数不是数字时忽略整条消息', () => {
    const ws = connect()
    const store = useNotificationStore()
    store.unreadCount = 3

    ws.receive({ type: 'NOTIFICATION', unreadCount: '5', notificationId: 1, title: '标题', createdAt: '2026-12-22T10:30:00' })

    expect(store.unreadCount).toBe(3)
    expect(store.listVersion).toBe(0)
  })

  it('pong 和非 JSON 消息被忽略', () => {
    const ws = connect()
    const store = useNotificationStore()

    ws.receiveText('pong')
    ws.receiveText('not-json')

    expect(store.unreadCount).toBe(0)
  })
})

describe('通知 store：心跳', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.useFakeTimers()
    mocks.token = 'token-123'
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('连接打开后每 25 秒发送一次 ping', () => {
    const ws = connect()

    // 连接打开前不发送心跳
    vi.advanceTimersByTime(30_000)
    expect(ws.send).not.toHaveBeenCalled()

    ws.open()
    vi.advanceTimersByTime(24_999)
    expect(ws.send).not.toHaveBeenCalled()

    vi.advanceTimersByTime(1)
    expect(ws.send).toHaveBeenCalledTimes(1)
    expect(ws.send).toHaveBeenLastCalledWith('ping')

    vi.advanceTimersByTime(25_000)
    expect(ws.send).toHaveBeenCalledTimes(2)
  })

  it('连接关闭后停止发送心跳', () => {
    const ws = connect()
    ws.open()
    vi.advanceTimersByTime(25_000)
    expect(ws.send).toHaveBeenCalledTimes(1)

    ws.serverClose()
    vi.advanceTimersByTime(60_000)

    expect(ws.send).toHaveBeenCalledTimes(1)
  })
})

describe('通知 store：断线重连', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.useFakeTimers()
    mocks.token = 'token-123'
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('连接断开后 1 秒自动重连', () => {
    connect().serverClose()

    vi.advanceTimersByTime(999)
    expect(FakeWebSocket.instances).toHaveLength(1)

    vi.advanceTimersByTime(1)
    expect(FakeWebSocket.instances).toHaveLength(2)
  })

  it('连续断开时重连间隔按指数增加', () => {
    connect().serverClose()
    vi.advanceTimersByTime(1000)
    expect(FakeWebSocket.instances).toHaveLength(2)

    FakeWebSocket.latest().serverClose()
    vi.advanceTimersByTime(1999)
    expect(FakeWebSocket.instances).toHaveLength(2)
    vi.advanceTimersByTime(1)
    expect(FakeWebSocket.instances).toHaveLength(3)

    FakeWebSocket.latest().serverClose()
    vi.advanceTimersByTime(3999)
    expect(FakeWebSocket.instances).toHaveLength(3)
    vi.advanceTimersByTime(1)
    expect(FakeWebSocket.instances).toHaveLength(4)
  })

  it('重连间隔最长 30 秒', () => {
    connect()
    // 让连接连续失败 8 次
    for (let attempt = 0; attempt < 8; attempt++) {
      FakeWebSocket.latest().serverClose()
      vi.advanceTimersByTime(30_000)
    }
    const attempts = FakeWebSocket.instances.length

    FakeWebSocket.latest().serverClose()
    vi.advanceTimersByTime(29_999)
    expect(FakeWebSocket.instances).toHaveLength(attempts)
    vi.advanceTimersByTime(1)
    expect(FakeWebSocket.instances).toHaveLength(attempts + 1)
  })

  it('重连成功后重连次数归零', () => {
    connect().serverClose()
    vi.advanceTimersByTime(1000)
    FakeWebSocket.latest().open()

    FakeWebSocket.latest().serverClose()
    vi.advanceTimersByTime(1000)

    expect(FakeWebSocket.instances).toHaveLength(3)
  })

  it('重连时使用当前最新的 access token', () => {
    connect().serverClose()
    mocks.token = 'token-456'

    vi.advanceTimersByTime(1000)

    expect(new URL(FakeWebSocket.latest().url).searchParams.get('token')).toBe('token-456')
  })

  it('手动断开后不再重连', () => {
    const ws = connect()
    ws.open()
    const store = useNotificationStore()

    store.disconnectWebSocket()
    vi.advanceTimersByTime(60_000)

    expect(ws.close).toHaveBeenCalledTimes(1)
    expect(FakeWebSocket.instances).toHaveLength(1)
  })

  it('手动断开时取消尚未执行的重连', () => {
    const store = useNotificationStore()
    connect().serverClose()

    store.disconnectWebSocket()
    vi.advanceTimersByTime(60_000)

    expect(FakeWebSocket.instances).toHaveLength(1)
  })

  it('退出登录（access token 已清除）后不再重连', () => {
    const ws = connect()
    mocks.token = null

    ws.serverClose()
    vi.advanceTimersByTime(60_000)

    expect(FakeWebSocket.instances).toHaveLength(1)
  })

  it.fails('旧连接延迟到达的关闭事件不影响新连接的心跳（已知缺陷，修复后应改为通过）', () => {
    const store = useNotificationStore()
    const oldSocket = connect()
    oldSocket.open()

    // 退出后立即重新进入：新连接已打开，旧连接的关闭事件此时才到达
    store.disconnectWebSocket()
    const newSocket = connect()
    newSocket.open()
    vi.advanceTimersByTime(0)
    vi.advanceTimersByTime(25_000)

    expect(newSocket.send).toHaveBeenCalledWith('ping')
  })
})

describe('通知 store：推送队列', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.useFakeTimers()
    mocks.token = 'token-123'
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('取出推送队列后队列被清空', () => {
    const ws = connect()
    const store = useNotificationStore()
    ws.receive({ type: 'NOTIFICATION', unreadCount: 1, notificationId: 1, title: '第一条', createdAt: '2026-12-22T10:30:00' })
    ws.receive({ type: 'NOTIFICATION', unreadCount: 2, notificationId: 2, title: '第二条', createdAt: '2026-12-22T10:31:00' })

    expect(store.takePushedNotifications().map((item) => item.id)).toEqual([1, 2])
    expect(store.takePushedNotifications()).toEqual([])
  })

  it('清空推送队列不影响未读数', () => {
    const ws = connect()
    const store = useNotificationStore()
    ws.receive({ type: 'NOTIFICATION', unreadCount: 1, notificationId: 1, title: '第一条', createdAt: '2026-12-22T10:30:00' })

    store.clearPushedNotifications()

    expect(store.takePushedNotifications()).toEqual([])
    expect(store.unreadCount).toBe(1)
  })
})
