import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { Empty, Pagination, Spin, Tabs } from 'ant-design-vue'
import { createPinia } from 'pinia'
import NotificationListPage from '@/pages/notification/NotificationListPage.vue'
import { useNotificationStore } from '@/stores/notification'
import { FakeWebSocket } from '@/test/fakeWebSocket'
import type { NotificationSummary } from '@/types/notification'

const mocks = vi.hoisted(() => ({
  token: null as string | null,
  getNotifications: vi.fn(),
  push: vi.fn(),
  messageError: vi.fn(),
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: mocks.push }),
}))

vi.mock('ant-design-vue', async (importOriginal) => {
  const actual = await importOriginal<typeof import('ant-design-vue')>()
  return { ...actual, message: { ...actual.message, error: mocks.messageError } }
})

vi.mock('@/auth/session', () => ({
  getAccessToken: () => mocks.token,
}))

vi.mock('@/api/notification', () => ({
  getNotifications: mocks.getNotifications,
}))

/** 构造一条消息列表数据 */
function summary(id: number, title: string, read = false): NotificationSummary {
  return { id, title, read, createdAt: '2026-12-22T10:30:00' }
}

/** 模拟后端通过 WebSocket 推送一条新通知 */
async function pushNotification(payload: Record<string, unknown>) {
  FakeWebSocket.latest().receive({
    type: 'NOTIFICATION',
    unreadCount: 1,
    notificationId: 99,
    title: '新推送的通知',
    createdAt: '2026-12-22T11:00:00',
    ...payload,
  })
  await flushPromises()
}

/** 当前页面展示的消息标题，按展示顺序排列 */
function titles(wrapper: VueWrapper) {
  return Array.from((wrapper.element as HTMLElement).querySelectorAll('.message-row__title'))
    .map((item) => item.textContent)
}

describe('NotificationListPage', () => {
  let wrapper: VueWrapper | undefined

  beforeEach(() => {
    mocks.token = 'token-123'
    mocks.getNotifications.mockResolvedValue({ records: [summary(2, '第二条'), summary(1, '第一条', true)], total: 2 })
  })

  afterEach(() => {
    wrapper?.unmount()
  })

  /** 挂载消息列表页并等待首次加载完成；WebSocket 连接由铃铛组件负责，这里直接让 store 建立连接 */
  async function mountPage() {
    const pinia = createPinia()
    useNotificationStore(pinia).connectWebSocket()
    wrapper = mount(NotificationListPage, {
      global: {
        plugins: [pinia],
        components: {
          'a-tabs': Tabs,
          'a-tab-pane': Tabs.TabPane,
          'a-spin': Spin,
          'a-empty': Empty,
          'a-pagination': Pagination,
        },
      },
    })
    await flushPromises()
    return wrapper
  }

  it('进入页面时按“全部、第 1 页、每页 10 条”加载消息', async () => {
    await mountPage()

    expect(mocks.getNotifications).toHaveBeenCalledTimes(1)
    expect(mocks.getNotifications).toHaveBeenLastCalledWith({ tab: 'all', page: 1, size: 10 })
  })

  it('展示接口返回的消息和总数', async () => {
    const page = await mountPage()

    expect(titles(page)).toEqual(['第二条', '第一条'])
    expect(page.text()).toContain('共 2 条消息')
  })

  it('已读消息带有已读样式', async () => {
    const page = await mountPage()

    const rows = page.element.querySelectorAll('.message-row')
    expect(rows[1].classList.contains('message-row--read')).toBe(true)
    expect(rows[0].classList.contains('message-row--read')).toBe(false)
  })

  it('没有消息时展示空状态', async () => {
    mocks.getNotifications.mockResolvedValue({ records: [], total: 0 })

    const page = await mountPage()

    expect(page.text()).toContain('暂无消息')
    expect(page.element.querySelector('.message-row')).toBeNull()
  })

  it('加载失败时提示错误并清空列表', async () => {
    mocks.getNotifications.mockRejectedValue(new Error('服务器异常'))

    const page = await mountPage()

    expect(mocks.messageError).toHaveBeenCalledWith('服务器异常')
    expect(page.element.querySelector('.message-row')).toBeNull()
  })

  it('切换到“未读”标签页时回到第 1 页并按标签页重新加载', async () => {
    const page = await mountPage()
    mocks.getNotifications.mockClear()

    await page.findAll('[role="tab"]').find((tab) => tab.text() === '未读')!.trigger('click')
    await flushPromises()

    expect(mocks.getNotifications).toHaveBeenCalledTimes(1)
    expect(mocks.getNotifications).toHaveBeenLastCalledWith({ tab: 'unread', page: 1, size: 10 })
  })

  it('切换标签页后，较早发出的请求返回的结果不会覆盖当前列表', async () => {
    // 第一个请求（全部）迟迟不返回
    let resolveFirst!: (value: unknown) => void
    mocks.getNotifications.mockImplementationOnce(() => new Promise((resolve) => { resolveFirst = resolve }))
    const page = await mountPage()
    mocks.getNotifications.mockResolvedValue({ records: [summary(5, '未读消息')], total: 1 })

    await page.findAll('[role="tab"]').find((tab) => tab.text() === '未读')!.trigger('click')
    await flushPromises()
    resolveFirst({ records: [summary(1, '过期的结果')], total: 1 })
    await flushPromises()

    expect(titles(page)).toEqual(['未读消息'])
  })

  it('点击消息时跳转到对应的详情页', async () => {
    const page = await mountPage()

    await page.findAll('.message-row')[1].trigger('click')

    expect(mocks.push).toHaveBeenCalledWith('/notifications/1')
  })

  describe('WebSocket 推送新通知', () => {
    it('在“全部”标签页第 1 页时，新通知直接插入列表顶部并更新总数，不重新请求', async () => {
      const page = await mountPage()
      mocks.getNotifications.mockClear()

      await pushNotification({})

      expect(titles(page)).toEqual(['新推送的通知', '第二条', '第一条'])
      expect(page.text()).toContain('共 3 条消息')
      expect(mocks.getNotifications).not.toHaveBeenCalled()
    })

    it('插入的新通知按未读样式展示', async () => {
      const page = await mountPage()

      await pushNotification({})

      const first = page.element.querySelector('.message-row')
      expect(first?.classList.contains('message-row--read')).toBe(false)
    })

    it('列表满一页时，插入后仍只保留每页条数', async () => {
      const records = Array.from({ length: 10 }, (_, index) => summary(index + 1, `消息 ${index + 1}`))
      mocks.getNotifications.mockResolvedValue({ records, total: 10 })
      const page = await mountPage()

      await pushNotification({})

      const items = titles(page)
      expect(items).toHaveLength(10)
      expect(items[0]).toBe('新推送的通知')
    })

    it('在“已读”标签页时不插入列表也不更新总数', async () => {
      const page = await mountPage()
      await page.findAll('[role="tab"]').find((tab) => tab.text() === '已读')!.trigger('click')
      await flushPromises()

      await pushNotification({})

      expect(titles(page)).not.toContain('新推送的通知')
      expect(page.text()).not.toContain('共 3 条消息')
    })

    it('不在第 1 页时只更新总数，不改动当前页列表', async () => {
      const page = await mountPage()
      mocks.getNotifications.mockResolvedValue({ records: [summary(11, '第二页消息')], total: 25 })
      page.findComponent(Pagination).vm.$emit('change', 2, 10)
      await flushPromises()

      await pushNotification({})

      expect(titles(page)).toEqual(['第二页消息'])
      expect(page.text()).toContain('共 26 条消息')
    })

    it('编号重复的推送不会重复插入列表', async () => {
      const page = await mountPage()

      await pushNotification({ notificationId: 2 })

      expect(titles(page)).toEqual(['第二条', '第一条'])
    })

    it('未读数同步消息不会改动列表', async () => {
      const page = await mountPage()

      FakeWebSocket.latest().receive({ type: 'UNREAD_SYNC', unreadCount: 4 })
      await flushPromises()

      expect(titles(page)).toEqual(['第二条', '第一条'])
      expect(page.text()).toContain('共 2 条消息')
    })
  })
})
