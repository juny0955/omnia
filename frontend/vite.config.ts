import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// 백엔드와 같은 OMNIA_DEV_SERVER_PORT를 따라간다.
const backendPort = process.env.OMNIA_DEV_SERVER_PORT || '8080'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': { target: `http://localhost:${backendPort}` },
    },
  },
})
