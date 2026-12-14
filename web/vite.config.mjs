import { defineConfig } from 'vite'
const backend = 'http://127.0.0.1:18763'
export default defineConfig({
  server: {
    host: '127.0.0.1',
    port: 5173,
    strictPort: true,
    proxy: {
      '/api': { target: backend },
      '/ws': { target: backend, ws: true }
    }
  }
})
