/// <reference types="vitest/config" />
import path from 'node:path';
import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

// One .env file at the repository root serves both backend and frontend.
// Only variables prefixed with VITE_ are exposed to browser code.
const envDir = path.resolve(import.meta.dirname, '..');

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, envDir, '');
  const backendUrl = env.DEV_BACKEND_URL || 'http://localhost:8080';

  return {
    envDir,
    plugins: [react()],
    server: {
      port: Number(env.FRONTEND_DEV_PORT || 5173),
      strictPort: true,
      proxy: {
        '/api': { target: backendUrl, changeOrigin: false },
      },
    },
    test: {
      environment: 'jsdom',
      globals: true,
      setupFiles: ['./src/test/setup.ts'],
    },
  };
});
