import { vi } from 'vitest'

/**
 * 可控的 WebSocket 替身：记录创建的连接，由测试手动触发打开、收到消息、关闭等事件。
 */
export class FakeWebSocket {
  static readonly CONNECTING = 0
  static readonly OPEN = 1
  static readonly CLOSING = 2
  static readonly CLOSED = 3

  // 按创建顺序保存全部连接
  static instances: FakeWebSocket[] = []

  readyState = FakeWebSocket.CONNECTING
  // 发送过的全部内容
  sent: string[] = []
  onopen: (() => void) | null = null
  onmessage: ((event: { data: string }) => void) | null = null
  onclose: (() => void) | null = null
  onerror: (() => void) | null = null

  constructor(public readonly url: string) {
    FakeWebSocket.instances.push(this)
  }

  send = vi.fn((data: string) => {
    this.sent.push(data)
  })

  close = vi.fn(() => {
    if (this.readyState === FakeWebSocket.CLOSED) return
    this.readyState = FakeWebSocket.CLOSED
    // 浏览器中 close 事件是异步派发的
    setTimeout(() => this.onclose?.(), 0)
  })

  /** 模拟连接建立 */
  open() {
    this.readyState = FakeWebSocket.OPEN
    this.onopen?.()
  }

  /** 模拟收到一条 JSON 消息 */
  receive(payload: unknown) {
    this.onmessage?.({ data: JSON.stringify(payload) })
  }

  /** 模拟收到一条原始文本消息 */
  receiveText(data: string) {
    this.onmessage?.({ data })
  }

  /** 模拟服务端或网络断开连接 */
  serverClose() {
    this.readyState = FakeWebSocket.CLOSED
    this.onclose?.()
  }

  /** 最近创建的连接 */
  static latest(): FakeWebSocket {
    return FakeWebSocket.instances[FakeWebSocket.instances.length - 1]
  }

  /** 清空已记录的连接 */
  static reset() {
    FakeWebSocket.instances = []
  }
}
