import { defineConfig } from '@playwright/test'

// Needs the app running (services, backend with the local profile, frontend).
export default defineConfig({
  testDir: './e2e',
  workers: 1, // the tests share one sample account, so run them one after another
  use: {
    baseURL: process.env.E2E_URL ?? 'http://localhost:5173',
    channel: 'chrome', // the installed Google Chrome
    viewport: { width: 390, height: 844 }, // phone width
    screenshot: 'only-on-failure',
  },
})
