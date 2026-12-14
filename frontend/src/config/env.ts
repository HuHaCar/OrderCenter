/**
 * 前端环境配置。
 *
 * 同一个前端包部署到不同域名时，根据 window.location.hostname 选择 API 地址。
 * 真实域名确定后，只需要修改这个映射表，不需要改 main.ts。
 */
interface EnvironmentConfig {
  name: string
  apiBaseUrl: string
}

const ENVIRONMENTS: Record<string, EnvironmentConfig> = {
  // 本地开发
  localhost: {
    name: 'local',
    apiBaseUrl: 'http://localhost:8080/api',
  },
  '127.0.0.1': {
    name: 'local',
    apiBaseUrl: 'http://127.0.0.1:8080/api',
  },

  // 开发环境，按实际域名替换
  'dev-order.example.com': {
    name: 'dev',
    apiBaseUrl: 'https://dev-api-order.example.com/api',
  },

  // SIT 环境，按实际域名替换
  'sit-order.example.com': {
    name: 'sit',
    apiBaseUrl: 'https://sit-api-order.example.com/api',
  },

  // 生产环境，按实际域名替换
  'order.example.com': {
    name: 'prod',
    apiBaseUrl: 'https://api-order.example.com/api',
  },
  'www.order.example.com': {
    name: 'prod',
    apiBaseUrl: 'https://api-order.example.com/api',
  },
  '106.53.67.252': {
    name: 'prod',
    apiBaseUrl: 'http://106.53.67.252:8080/api',
  }
}

function isPrivateIpv4(hostname: string) {
  return /^10\./.test(hostname)
    || /^192\.168\./.test(hostname)
    || /^172\.(1[6-9]|2\d|3[0-1])\./.test(hostname)
}

function resolveEnvironment(): EnvironmentConfig | null {
  const hostname = window.location.hostname.toLowerCase()
  const configured = ENVIRONMENTS[hostname]
  if (configured) {
    return configured
  }

  // 局域网 IP 调试时默认访问同一台机器的 8080 后端
  if (isPrivateIpv4(hostname)) {
    return {
      name: 'local',
      apiBaseUrl: `http://${hostname}:8080/api`,
    }
  }
  return null
}

const currentEnvironment = resolveEnvironment()

if (!currentEnvironment) {
  // 未知域名时保留同源 /api 作为兜底，并提示补充配置
  console.warn(
    `[env] 未配置当前域名 ${window.location.hostname} 的 API 地址，` +
    '将使用同源 /api。',
  )
}

export const environmentName = currentEnvironment?.name ?? 'unknown'
export const apiBaseUrl = (currentEnvironment?.apiBaseUrl ?? '/api')
  .replace(/\/+$/, '')
