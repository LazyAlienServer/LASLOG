import { defineConfig } from '@playwright/test'

const baseURL = `http://127.0.0.1:${process.env.LASLOG_STATIC_TEST_PORT ?? '18091'}`

// Discover browser specs by default. Only cases that exercise the real Nuxt
// proxy or fixture-host forwarding belong in the complementary dev run.
export default defineConfig({
  testDir: './browser',
  outputDir: '../test-results/static',
  grepInvert: /@dev-fixture/,
  use: {
    baseURL,
    browserName: 'chromium',
    launchOptions: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE
      ? { executablePath: process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE }
      : {},
    trace: 'retain-on-failure',
  },
  webServer: {
    command: `${JSON.stringify(process.execPath)} tests/fixtures/static.mjs --isolated`,
    cwd: '..',
    url: baseURL,
    reuseExistingServer: false,
  },
})
