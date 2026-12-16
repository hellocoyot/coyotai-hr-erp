import { defineConfig } from '@playwright/test'

// Needs the app running (services, backend with the local profile, frontend).
export default defineConfig({
  testDir: './e2e',
  use: {
    baseURL: 'http://localhost:5173',
    channel: 'chrome', // the installed Google Chrome
    viewport: { width: 390, height: 844 }, // phone width
    screenshot: 'only-on-failure',
  },
})
