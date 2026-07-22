import { defineConfig } from '@playwright/test'

const baseURL = process.env.INTAVERN_ADMIN_REAL_E2E_BASE_URL ?? 'http://localhost:5174/admin/'

export default defineConfig({
  testDir: './tests/e2e-admin-real',
  outputDir: 'test-results/admin-real',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 60_000,
  expect: { timeout: 10_000 },
  reporter: [['line'], ['html', { outputFolder: 'playwright-report/admin-real', open: 'never' }]],
  use: {
    baseURL,
    channel: 'chrome',
    viewport: { width: 1440, height: 900 },
    reducedMotion: 'reduce',
    screenshot: 'only-on-failure',
    trace: 'off',
  },
  projects: [{ name: 'desktop-real-java' }],
})
