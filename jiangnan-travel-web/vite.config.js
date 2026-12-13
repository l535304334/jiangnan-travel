import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

const apiBase = process.env.JIANGNAN_API_BASE || 'http://localhost:8080'
const proxy = {
  '/api': { target: apiBase },
  '/ws': { target: apiBase, ws: true }
}

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  server: {
    port: 5173,
    proxy
  },
  preview: { proxy },
  test: {
    environment: 'jsdom',
    globals: true
  }
})
