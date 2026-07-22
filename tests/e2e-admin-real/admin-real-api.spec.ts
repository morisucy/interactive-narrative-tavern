import { expect, test, type Page, type Response } from '@playwright/test'

const adminEmail = process.env.INTAVERN_ADMIN_REAL_E2E_EMAIL ?? 'admin@example.com'
const adminPassword = process.env.INTAVERN_ADMIN_REAL_E2E_PASSWORD ?? 'Admin123456!'

function isApiPath(response: Response, path: string) {
  const request = response.request()
  return request.method() === 'GET' && new URL(response.url()).pathname === path
}

async function expectOk(response: Response, label: string) {
  expect(response.status(), `${label}: ${response.request().method()} ${response.url()}`).toBe(200)
}

async function expectWorkspace(page: Page, heading: string) {
  await expect(page.getByRole('heading', { name: heading, exact: true })).toBeVisible()
  const main = page.locator('main')
  await expect.poll(async () => (await main.innerText()).trim().length).toBeGreaterThan(20)
  await expect(main).not.toContainText('当前不可用')
  await expect(main).not.toContainText('加载失败')
  await expect(main).not.toContainText('正在加载...')
}

test('Admin Console authenticates, refreshes, and loads core workspaces from the real Java API', async ({ page }) => {
  const pageErrors: string[] = []
  const failedApiRequests: string[] = []
  const rejectedApiResponses: string[] = []
  let authenticated = false

  page.on('pageerror', error => pageErrors.push(error.message))
  page.on('requestfailed', request => {
    if (new URL(request.url()).pathname.startsWith('/api/v1/')) {
      failedApiRequests.push(`${request.method()} ${request.url()}: ${request.failure()?.errorText ?? 'failed'}`)
    }
  })
  page.on('response', response => {
    const request = response.request()
    const path = new URL(response.url()).pathname
    const status = response.status()
    const anonymousRefresh = !authenticated
      && request.method() === 'POST'
      && path === '/api/v1/auth/refresh'
      && status === 401
    if (path.startsWith('/api/v1/')
      && !anonymousRefresh
      && (status === 401 || status === 403 || status >= 500)) {
      rejectedApiResponses.push(`${request.method()} ${path}: ${status}`)
    }
  })

  await page.goto('./')
  await expect(page.getByRole('heading', { name: '管理端登录' })).toBeVisible()

  const loginResponsePromise = page.waitForResponse(response => (
    response.request().method() === 'POST'
      && new URL(response.url()).pathname === '/api/v1/auth/login'
  ))
  const initialAccountsPromise = page.waitForResponse(response => isApiPath(response, '/api/v1/admin/accounts'))
  await page.getByLabel('邮箱').fill(adminEmail)
  await page.getByLabel('密码').fill(adminPassword)
  await page.getByRole('button', { name: '登录' }).click()
  await expectOk(await loginResponsePromise, '管理员登录')
  authenticated = true
  await expectOk(await initialAccountsPromise, '账号列表')
  await expectWorkspace(page, '玩家支持')

  for (const menu of ['玩家支持', '冒险诊断', '测试控制台']) {
    await expect(page.getByRole('link', { name: menu, exact: true })).toBeVisible()
  }

  const refreshResponsePromise = page.waitForResponse(response => (
    response.request().method() === 'POST'
      && new URL(response.url()).pathname === '/api/v1/auth/refresh'
  ))
  const refreshedAccountsPromise = page.waitForResponse(response => isApiPath(response, '/api/v1/admin/accounts'))
  await page.reload()
  await expectOk(await refreshResponsePromise, '会话刷新')
  await expectOk(await refreshedAccountsPromise, '刷新后的账号列表')
  await expectWorkspace(page, '玩家支持')
  await expect(page.getByRole('heading', { name: '管理端登录' })).toHaveCount(0)

  const adventuresPromise = page.waitForResponse(response => isApiPath(response, '/api/v1/admin/adventures'))
  await page.getByRole('link', { name: '冒险诊断', exact: true }).click()
  await expectOk(await adventuresPromise, '冒险列表')
  await expectWorkspace(page, '冒险诊断')

  const testConsolePromise = page.waitForResponse(response => isApiPath(response, '/api/v1/admin/test-console'))
  await page.getByRole('link', { name: '测试控制台', exact: true }).click()
  await expectOk(await testConsolePromise, '测试控制台状态')
  await expectWorkspace(page, '测试控制台')
  await expect(page.getByRole('heading', { name: '场景目录' })).toBeVisible()

  const logoutResponsePromise = page.waitForResponse(response => (
    response.request().method() === 'POST'
      && new URL(response.url()).pathname === '/api/v1/auth/logout'
  ))
  await page.getByRole('button', { name: '退出', exact: true }).click()
  await expectOk(await logoutResponsePromise, '管理员退出')
  await expect(page.getByRole('heading', { name: '管理端登录' })).toBeVisible()

  expect(rejectedApiResponses, '登录成功后的 API 不得返回 401、403 或 5xx').toEqual([])
  expect(failedApiRequests, '真实 Java API 请求不得出现网络失败').toEqual([])
  expect(pageErrors, 'Admin 页面不得出现未捕获的 JavaScript 异常').toEqual([])
})
