import type { ShippingOption } from '@/types/order'

const CACHE_KEY = 'oc:offline:shipping-options:v1'
const CACHE_TTL = 7 * 24 * 60 * 60 * 1000

interface CachedShippingOptions {
  savedAt: number
  options: ShippingOption[]
}

/**
 * 运输方式是低频变化的字典数据，允许在接口不可用时回退到本地缓存。
 * 缓存内容不包含用户隐私或订单数据。
 */
export function readShippingOptionsCache(): ShippingOption[] | null {
  try {
    const raw = localStorage.getItem(CACHE_KEY)
    if (!raw) return null

    const cached = JSON.parse(raw) as CachedShippingOptions
    if (!cached || !Array.isArray(cached.options)) {
      localStorage.removeItem(CACHE_KEY)
      return null
    }
    if (Date.now() - cached.savedAt > CACHE_TTL) {
      localStorage.removeItem(CACHE_KEY)
      return null
    }
    return cached.options
  } catch {
    // 本地存储被禁用或内容损坏时，不影响在线请求。
    return null
  }
}

export function writeShippingOptionsCache(options: ShippingOption[]) {
  try {
    const cached: CachedShippingOptions = {
      savedAt: Date.now(),
      options,
    }
    localStorage.setItem(CACHE_KEY, JSON.stringify(cached))
  } catch {
    // 本地存储失败时继续使用在线数据。
  }
}

export function clearShippingOptionsCache() {
  try {
    localStorage.removeItem(CACHE_KEY)
  } catch {
    // 忽略存储不可用。
  }
}
