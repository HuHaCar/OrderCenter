import { beforeEach, vi } from 'vitest'
import { FakeWebSocket } from './fakeWebSocket'

// 用替身代替真实 WebSocket，避免单元测试发起网络连接
vi.stubGlobal('WebSocket', FakeWebSocket)

// jsdom 没有实现 matchMedia，ant-design-vue 的标签页等组件依赖它
Object.defineProperty(window, 'matchMedia', {
  writable: true,
  value: vi.fn((query: string) => ({
    matches: false,
    media: query,
    onchange: null,
    addListener: vi.fn(),
    removeListener: vi.fn(),
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
    dispatchEvent: vi.fn(),
  })),
})

beforeEach(() => {
  FakeWebSocket.reset()
})
