import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],

  server: {
    port: 5173,
    strictPort: true,

    proxy: {
      '/api/products': {
        target: 'http://127.0.0.1:8081',
        changeOrigin: true
      },

      '/api/inventory': {
        target: 'http://127.0.0.1:8082',
        changeOrigin: true
      },

      '/api/orders': {
        target: 'http://127.0.0.1:8083',
        changeOrigin: true
      },

      '/api/users': {
        target: 'http://127.0.0.1:8084',
        changeOrigin: true
      },

      '/api/flash-sales': {
        target: 'http://127.0.0.1:8085',
        changeOrigin: true
      }
    }
  }
})
