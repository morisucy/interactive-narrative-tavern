import { defineConfig } from '@playwright/test'

const baseURL = process.env.INTAVERN_E2E_BASE_URL ?? 'http://127.0.0.1:5173'

const viewports = [
  { name: 'phone-360', width: 360, height: 800, touch: true },
  { name: 'phone-390', width: 390, height: 844, touch: true },
  { name: 'tablet-768', width: 768, height: 1024, touch: true },
  { name: 'desktop-1440', width: 1440, height: 900, touch: false },
]

export default defineConfig({
  testDir: './tests/e2e',
  outputDir: 'test-results/player',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  timeout: 120_000,
  expect: { timeout: 15_000 },
  reporter: [['line'], ['html', { outputFolder: 'playwright-report/player', open: 'never' }]],
  use: {
    baseURL,
    channel: 'chrome',
    reducedMotion: 'reduce',
    screenshot: 'only-on-failure',
    trace: 'retain-on-failure',
  },
  projects: viewports.map(({ name, width, height, touch }) => ({
    name,
    use: {
      viewport: { width, height },
      hasTouch: touch,
      isMobile: touch,
    },
  })),
})
