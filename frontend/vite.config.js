import { fileURLToPath, URL } from 'node:url'
import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { amapDevProxy } from './src/dev/amap-proxy.mjs'

export default defineConfig(({ mode }) => ({
  plugins: [
    amapDevProxy({ ...loadEnv(mode, process.cwd(), ''), ...process.env }),
    vue(),
    AutoImport({
      imports: ['vue', 'vue-router', 'pinia'],
      resolvers: [ElementPlusResolver()],
      dts: false
    }),
    Components({
      resolvers: [ElementPlusResolver({ importStyle: false })],
      dts: false
    })
  ],
  server: {
    port: 5174,
    proxy: {
      '/api': {
        target: 'http://localhost:9000',
        changeOrigin: true
      },
      '/static': {
        target: 'http://localhost:9000',
        changeOrigin: true
      }
    }
  },
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  esbuild: {
    drop: mode === 'production' ? ['console', 'debugger'] : []
  },
  build: {
    chunkSizeWarningLimit: 1000,
    rollupOptions: {
      output: {
        manualChunks(id) {
          if (!id.includes('node_modules')) return
          const path = id.replace(/\\/g, '/')

          // 精确的包名匹配必须放在最前：@element-plus/icons-vue、vue-router 这类
          // 包名本身含 "vue"，一旦先跑宽松的 includes('vue') 就会被提前截走，
          // 后面的分支永远命中不到（element-icons chunk 曾因此从未生成）。
          if (path.includes('/node_modules/@element-plus/icons-vue/')) {
            return 'element-icons'
          }
          if (path.includes('/node_modules/element-plus/')) {
            return 'element-plus'
          }
          if (
            path.includes('/node_modules/echarts/')
            || path.includes('/node_modules/zrender/')
          ) {
            return 'echarts-vendor'
          }
          if (
            path.includes('/node_modules/marked/')
            || path.includes('/node_modules/dompurify/')
          ) {
            return 'markdown-vendor'
          }
          if (path.includes('/node_modules/axios/')) {
            return 'network-vendor'
          }
          if (/\/node_modules\/(vue|vue-router|pinia|@vue)\//.test(path)) {
            return 'vue-vendor'
          }
        }
      }
    }
  }
}))
