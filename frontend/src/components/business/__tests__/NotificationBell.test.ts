import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { Badge, Button } from 'ant-design-vue'
import { createPinia } from 'pinia'
import NotificationBell from '@/components/business/NotificationBell.vue'
import { FakeWebSocket } from '@/test/fakeWebSocket'

const mocks = vi.hoisted(() => ({
  token: null as string | null,
  getUnreadCount: vi.fn(),
  push: vi.fn(),
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: mocks.push }),
}))

vi.mock('@/auth/session', () => ({
  getAccessToken: () => mocks.token,
}))

vi.mock('@/api/notification', () => ({
  getUnreadCount: mocks.getUnreadCount,
}))

/** 角标显示的未读数；没有角标或角标被隐藏时为 null */
function badgeText(bell: VueWrapper) {
  // 未读数为 0 时 antd 仍保留角标元素，只是标记为不显示
  const badge = (bell.element as HTMLElement).querySelector<HTMLElement>('.ant-badge-count')
  if (!badge || badge.dataset.show === 'false') return null
  return badge.textContent
}

describe('NotificationBell', () => {
  let wrapper: VueWrapper | undefined

  beforeEach(() => {
    mocks.token = 'token-123'
  })

  afterEach(() => {
    wrapper?.unmount()
  })

  /** 挂载铃铛并等待首次未读数请求完成 */
  async function mountBell() {
    wrapper = mount(NotificationBell, {
      global: {
        plugins: [createPinia()],
        components: { 'a-badge': Badge, 'a-button': Button },
      },
    })
    await flushPromises()
    return wrapper
  }

  it('挂载时只请求一次未读数，之后由 WebSocket 推送更新', async () => {
    mocks.getUnreadCount.mockResolvedValue({ unreadCount: 6 })

    const bell = await mountBell()

    expect(mocks.getUnreadCount).toHaveBeenCalledTimes(1)
    expect(badgeText(bell)).toBe('6')
  })

  it('挂载时建立一个 WebSocket 连接', async () => {
    await mountBell()

    expect(FakeWebSocket.instances).toHaveLength(1)
    expect(new URL(FakeWebSocket.latest().url).pathname).toBe('/ws/notifications')
  })

  it('未读数为 0 时不显示数字角标', async () => {
    mocks.getUnreadCount.mockResolvedValue({ unreadCount: 0 })

    const bell = await mountBell()

    expect(badgeText(bell)).toBeNull()
  })

  it('未读数超过 99 时显示为 99+', async () => {
    mocks.getUnreadCount.mockResolvedValue({ unreadCount: 150 })

    const bell = await mountBell()

    expect(badgeText(bell)).toBe('99+')
  })

  it('收到 WebSocket 推送后角标立即更新，且不再请求未读数接口', async () => {
    const bell = await mountBell()

    FakeWebSocket.latest().receive({ type: 'UNREAD_SYNC', unreadCount: 3 })
    await flushPromises()

    expect(badgeText(bell)).toBe('3')
    expect(mocks.getUnreadCount).toHaveBeenCalledTimes(1)
  })

  it('没有 access token 时不建立连接，未读数仍通过接口获取', async () => {
    mocks.token = null
    mocks.getUnreadCount.mockResolvedValue({ unreadCount: 2 })

    const bell = await mountBell()

    expect(FakeWebSocket.instances).toHaveLength(0)
    expect(badgeText(bell)).toBe('2')
  })

  it('点击铃铛跳转到消息列表页', async () => {
    const bell = await mountBell()

    await bell.find('button.notification-bell').trigger('click')

    expect(mocks.push).toHaveBeenCalledWith('/notifications')
  })

  it('卸载时断开 WebSocket 连接', async () => {
    const bell = await mountBell()
    const ws = FakeWebSocket.latest()

    bell.unmount()
    wrapper = undefined

    expect(ws.close).toHaveBeenCalledTimes(1)
  })
})
