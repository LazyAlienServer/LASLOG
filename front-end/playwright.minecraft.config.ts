import { defineConfig } from '@playwright/test'

// Exercise the actual generated confirmation page with the focused browser contracts.
export default defineConfig({
  testDir: './tests/browser',
  testMatch: 'minecraft-confirmation.spec.ts',
  use: { baseURL: 'http://127.0.0.1:18091', browserName: 'chromium' },
  webServer: {
    command: `${JSON.stringify(process.execPath)} tests/fixtures/static.mjs`,
    url: 'http://127.0.0.1:18091',
    reuseExistingServer: false,
  },
})
