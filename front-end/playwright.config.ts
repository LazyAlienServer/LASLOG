import { defineConfig } from '@playwright/test'

export default defineConfig({
  testDir: './tests/browser',
  fullyParallel: true,
  use: {
    baseURL: 'http://127.0.0.1:13000',
    browserName: 'chromium',
    launchOptions: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE
      ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE }
      : {},
  },
  webServer: [
    { command: 'node tests/fixtures/bff.mjs', url: 'http://127.0.0.1:18090/fixture-ready', reuseExistingServer: false },
    { command: 'node tests/fixtures/static.mjs', url: 'http://127.0.0.1:18091', reuseExistingServer: false },
    {
      command: 'yarn nuxt dev --host 127.0.0.1 --port 13000',
      url: 'http://127.0.0.1:13000',
      env: { LASLOG_DEV_BFF_TARGET: 'http://127.0.0.1:18090' },
      reuseExistingServer: false, timeout: 120000,
    },
  ],
})
