import { defineConfig } from '@playwright/test'

const port = Number(process.env.LASLOG_READER_TEST_PORT)
if (!Number.isInteger(port) || port < 1024 || port > 65535) throw new Error('Set LASLOG_READER_TEST_PORT to a free loopback port')
const baseURL = `http://127.0.0.1:${port}`

export default defineConfig({
  testDir: './tests/browser',
  testMatch: ['content-reader.spec.ts', 'content-drafts.spec.ts'],
  use: {
    baseURL, browserName: 'chromium',
    launchOptions: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE } : {},
  },
  webServer: {
    command: `${JSON.stringify(process.execPath)} tests/fixtures/static.mjs --isolated`,
    url: baseURL,
    env: { LASLOG_STATIC_TEST_PORT: String(port) },
    reuseExistingServer: false,
    timeout: 60_000,
  },
})
