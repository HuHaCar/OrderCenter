import { defineConfig, mergeConfig } from 'vitest/config'
import viteConfig from './vite.config'

// 单元测试配置：复用 vite.config.ts 的插件和 @ 别名，不改动生产构建配置
export default mergeConfig(
  viteConfig,
  defineConfig({
    test: {
      environment: 'jsdom',
      include: ['src/**/*.test.ts'],
      setupFiles: ['src/test/setup.ts'],
      clearMocks: true,
    },
  }),
)
