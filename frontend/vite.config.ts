import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

/**
 * Vite 开发服务器配置。
 * /api 代理目标通过环境变量 VITE_PROXY_TARGET 指定，未配置时默认指向
 * Docker 部署暴露的网关端口 6081（nginx 5080 → gateway 6081 → service 6091）。
 * 若使用本地 mvn spring-boot:run 启动的网关（本地 5100，端口段 5100~5199），请在 .env.local 中设置：
 *   VITE_PROXY_TARGET=http://localhost:5100
 * 注意：代理目标未启动时，Vite 会返回 503 Service Unavailable。
 */
export default defineConfig(({ mode }) => {
  // 读取 .env / .env.local 等文件中的变量（第三个参数为空字符串表示不限制前缀）
  const env = loadEnv(mode, process.cwd(), '')
  // 未显式配置时默认走已部署的 Docker 网关；本地 mvn 网关可用 VITE_PROXY_TARGET 覆盖
  const proxyTarget = env.VITE_PROXY_TARGET || 'http://localhost:5100'

  return {
    plugins: [vue()],
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url))
      }
    },
    server: {
      host: true,
      proxy: {
        '/api': {
          target: proxyTarget,
          changeOrigin: true
        }
      }
    }
  }
})
