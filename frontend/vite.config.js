import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  preview: { host: '0.0.0.0' },
  server: {
    host: '0.0.0.0',
    port: 5173,
    proxy: {
      '/api/orders': 'http://localhost:8081',
      '/api/products': 'http://localhost:8082',
      '/api/auth': 'http://localhost:8083',
      '/api/users': 'http://localhost:8083',
    },
  },
});
