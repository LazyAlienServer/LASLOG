import { defineConfig } from '@playwright/test'

const baseURL = `http://127.0.0.1:${process.env.LASLOG_STATIC_TEST_PORT ?? '18091'}`

// Unlike the dev and Minecraft-only configs, all API responses in this group
// are intercepted by the specs. Start only the generated site, not Nuxt or the BFF.
export default defineConfig({
  testDir: './browser',
  outputDir: '../test-results/static',
  testMatch: [
    'activity.spec.ts', 'minecraft-confirmation.spec.ts', 'session-management.spec.ts', 'premium-identity-release.spec.ts', 'project-creation.spec.ts',
    'entry.spec.ts', 'notifications.spec.ts', 'people.spec.ts', 'profile.spec.ts', 'refresh-policy.spec.ts',
    'servers.spec.ts', 'server-space.spec.ts', 'content-drafts.spec.ts', 'content-reader.spec.ts',
    'gateway-endpoints.spec.ts', 'gateway-console.spec.ts', 'admin-history.spec.ts', 'storage-admin.spec.ts',
    'server-queues.spec.ts', 'whitelist-review.spec.ts', 'renewal.spec.ts', 'bans.spec.ts',
    'entitlement-governance.spec.ts', 'server-deletion.spec.ts', 'server-lifecycle.spec.ts', 'visitor-assignments.spec.ts',
    'managed-members.spec.ts', 'admin-operations.spec.ts', 'authorization.spec.ts', 'platform-access.spec.ts',
    'visual-foundation.spec.ts', 'workspace-access.spec.ts', 'person-overview.spec.ts', 'global-search.spec.ts',
    'bulletin-centers.spec.ts', 'workspace-navigation.spec.ts',
    'project-gallery.spec.ts', 'project-business-state.spec.ts', 'project-work.spec.ts', 'work-catalogue.spec.ts',
    'project-task-graph.spec.ts', 'project-task-graph-flow.spec.ts', 'platform-content-governance.spec.ts',
    'project-activity.spec.ts', 'project-media.spec.ts', 'workspace-task-alerts.spec.ts',
  ],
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
