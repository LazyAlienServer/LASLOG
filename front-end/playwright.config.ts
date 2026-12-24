import { defineConfig } from '@playwright/test'

const appPort = Number(process.env.LASLOG_BROWSER_TEST_APP_PORT ?? '13000')
const bffPort = Number(process.env.LASLOG_BROWSER_TEST_BFF_PORT ?? '18090')
const staticPort = Number(process.env.LASLOG_BROWSER_TEST_STATIC_PORT ?? '18091')
const appOrigin = `http://127.0.0.1:${appPort}`
const bffOrigin = `http://127.0.0.1:${bffPort}`

export default defineConfig({
  testDir: './tests/browser',
  fullyParallel: true,
  use: {
    baseURL: appOrigin,
    browserName: 'chromium',
    launchOptions: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE
      ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE }
      : {},
  },
  webServer: [
    { command: 'node tests/fixtures/bff.mjs', url: `${bffOrigin}/fixture-ready`, reuseExistingServer: false },
    { command: 'node tests/fixtures/static.mjs', url: `http://127.0.0.1:${staticPort}`, reuseExistingServer: false },
    {
      command: `yarn nuxt dev --host 127.0.0.1 --port ${appPort}`,
      url: appOrigin,
      env: { LASLOG_DEV_BFF_TARGET: bffOrigin },
      reuseExistingServer: false, timeout: 120000,
    },
  ],
})
