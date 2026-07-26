import { expect, test, type APIRequestContext, type Page, type TestInfo } from '@playwright/test'

const apiUrl = process.env.INTAVERN_E2E_API_URL ?? 'http://127.0.0.1:3100'
const adminPassword = process.env.INTAVERN_E2E_ADMIN_PASSWORD ?? 'Admin123456!'

type Envelope<T> = { data?: T; code?: string; message?: string }

async function responseData<T>(response: Awaited<ReturnType<APIRequestContext['post']>>): Promise<T> {
  const body = await response.json() as Envelope<T>
  expect(response.ok(), body.message ?? body.code).toBeTruthy()
  expect(body.data).toBeDefined()
  return body.data as T
}

async function adminAccessToken(request: APIRequestContext): Promise<string> {
  const data = await responseData<{ accessToken: string }>(await request.post(`${apiUrl}/api/v1/auth/login`, {
    data: { email: 'admin@example.com', password: adminPassword },
  }))
  return data.accessToken
}

async function playerAccessToken(
  request: APIRequestContext,
  email: string,
  password: string,
): Promise<string> {
  const data = await responseData<{ accessToken: string }>(await request.post(`${apiUrl}/api/v1/auth/login`, {
    data: { email, password },
  }))
  return data.accessToken
}

async function activateScenario(
  request: APIRequestContext,
  token: string,
  code: string,
  scope: string,
  parameters: Record<string, string> = {},
): Promise<void> {
  await responseData(await request.post(`${apiUrl}/api/v1/admin/test-console/scenarios/${code}`, {
    headers: { Authorization: `Bearer ${token}` },
    data: { scope, ttlSeconds: 600, parameters },
  }))
}

async function adjustGenerationQuota(
  request: APIRequestContext,
  token: string,
  accountId: string,
  amount: number,
): Promise<void> {
  await responseData(await request.post(`${apiUrl}/api/v1/admin/accounts/${accountId}/quota-adjustments`, {
    headers: { Authorization: `Bearer ${token}` },
    data: {
      metric: 'GENERATION_COUNT',
      amount,
      reason: 'Issue 09 responsive journey quota state',
      effectiveFrom: new Date().toISOString(),
    },
  }))
}

async function waitForRound(page: Page, round: number): Promise<void> {
  await expect(page.getByTestId('adventure-round')).toContainText(`ROUND ${round}`)
  await expect(page.getByRole('button', { name: 'Read the letter' })).toBeEnabled()
}

async function currentRound(page: Page): Promise<number> {
  const text = await page.getByTestId('adventure-round').innerText()
  const round = Number(text.match(/\d+/)?.[0])
  if (!Number.isFinite(round)) throw new Error(`Invalid round label: ${text}`)
  return round
}

async function assertResponsiveState(
  page: Page,
  testInfo: TestInfo,
  checkpoint: string,
): Promise<void> {
  const health = await page.evaluate(() => {
    const bodyText = document.body.innerText.trim()
    const interactive = [...document.querySelectorAll<HTMLElement>('button, input, select, textarea')]
      .filter(element => {
        const style = getComputedStyle(element)
        const rect = element.getBoundingClientRect()
        return style.visibility !== 'hidden' && style.display !== 'none' && rect.width > 0 && rect.height > 0
      })
    const tooSmall = matchMedia('(pointer: coarse)').matches
      ? interactive
        .filter(element => !element.matches('input[type="checkbox"], input[type="radio"]'))
        .map(element => ({
          label: element.getAttribute('aria-label') || element.textContent?.trim().slice(0, 40) || element.tagName,
          width: Math.round(element.getBoundingClientRect().width),
          height: Math.round(element.getBoundingClientRect().height),
        }))
        .filter(rect => rect.width < 44 || rect.height < 44)
      : []
    const overlaps = interactive.flatMap((left, leftIndex) => interactive.slice(leftIndex + 1).flatMap(right => {
      const a = left.getBoundingClientRect()
      const b = right.getBoundingClientRect()
      const width = Math.min(a.right, b.right) - Math.max(a.left, b.left)
      const height = Math.min(a.bottom, b.bottom) - Math.max(a.top, b.top)
      return width > 1 && height > 1
        ? [{
            left: left.getAttribute('aria-label') || left.textContent?.trim().slice(0, 20),
            right: right.getAttribute('aria-label') || right.textContent?.trim().slice(0, 20),
          }]
        : []
    }))
    const dashboard = document.querySelector<HTMLElement>('[data-testid="gameplay-dashboard"]')
    const dashboardRect = dashboard?.getBoundingClientRect()
    return {
      bodyLength: bodyText.length,
      viewportWidth: window.innerWidth,
      documentWidth: document.documentElement.scrollWidth,
      tooSmall,
      overlaps,
      dashboardOutOfViewport: Boolean(dashboardRect && (dashboardRect.top < 0 || dashboardRect.bottom > window.innerHeight)),
    }
  })
  expect(health.bodyLength).toBeGreaterThan(20)
  expect(health.documentWidth).toBeLessThanOrEqual(health.viewportWidth + 1)
  expect(health.tooSmall).toEqual([])
  expect(health.overlaps).toEqual([])
  expect(health.dashboardOutOfViewport).toBeFalsy()
  await page.screenshot({
    path: testInfo.outputPath(`${checkpoint}.png`),
    fullPage: true,
    animations: 'disabled',
  })
}

async function submitFreeText(page: Page, text: string): Promise<void> {
  await page.getByLabel('自由行动').fill(text)
  await page.getByRole('button', { name: 'Send' }).click()
}

async function runFailedIntentScenario(
  page: Page,
  request: APIRequestContext,
  adminToken: string,
  accountId: string,
  scenarioCode: string,
  expectedMessage: string,
): Promise<void> {
  const failedRound = await currentRound(page)
  await activateScenario(request, adminToken, scenarioCode, accountId)
  await submitFreeText(page, '先停下来确认这条道路是否安全')
  await expect(page.getByRole('alert')).toContainText(expectedMessage)
  await expect(page.getByRole('button', { name: '重试' })).toBeVisible()
  await activateScenario(request, adminToken, 'FAKE_LLM_SUCCESS', accountId)
  await page.getByRole('button', { name: '重试' }).click()
  await waitForRound(page, failedRound + 1)
}

test('complete Java-owned M1 player journey remains responsive', async ({ page, request }, testInfo) => {
  const suffix = `${testInfo.project.name}-${Date.now()}-${Math.random().toString(16).slice(2)}`
  const email = `player-${suffix}@example.com`
  const password = 'PlayerE2e123!'
  const nickname = `旅人${suffix.slice(-6)}`
  const browserErrors: string[] = []
  const expectedScenarioErrors = new Set<string>()
  page.on('pageerror', error => browserErrors.push(error.message))
  page.on('console', message => {
    const expectedScenarioFailure = [...expectedScenarioErrors]
      .some(expectedMessage => message.text().includes(`Server rejected Player Intent: ${expectedMessage}`))
    if (message.type() === 'error'
      && !message.text().startsWith('Failed to load resource:')
      && !expectedScenarioFailure) {
      browserErrors.push(message.text())
    }
  })
  page.on('dialog', dialog => void dialog.accept())

  await page.goto('/')
  await expect(page.getByRole('heading', { name: '进入叙事酒馆' })).toBeVisible()
  await assertResponsiveState(page, testInfo, '01-login')

  await page.getByRole('button', { name: '没有账号？注册' }).click()
  await page.getByLabel('邮箱').fill(email)
  await page.getByLabel('密码', { exact: true }).fill(password)
  await page.getByLabel('确认密码').fill(password)
  await page.getByLabel('昵称').fill(nickname)
  const registrationResponse = page.waitForResponse(response =>
    response.url().includes('/api/v1/auth/register') && response.request().method() === 'POST')
  await page.getByRole('button', { name: '创建账号' }).click()
  const registration = await (await registrationResponse).json() as Envelope<{
    account?: { accountId?: string }
    authentication?: { account?: { accountId?: string } }
  }>
  const accountId = registration.data?.account?.accountId
    ?? registration.data?.authentication?.account?.accountId
  expect(accountId).toBeTruthy()
  await expect(page.getByText('交互式叙事酒馆')).toBeVisible()

  const adminToken = await adminAccessToken(request)
  await activateScenario(request, adminToken, 'FAKE_LLM_SUCCESS', accountId!)

  await page.getByRole('button', { name: '退出登录' }).first().click()
  await expect(page.getByRole('heading', { name: '进入叙事酒馆' })).toBeVisible()
  await page.getByLabel('邮箱').fill(email)
  await page.getByLabel('密码').fill(password)
  await page.getByRole('button', { name: '登录并进入酒馆' }).click()
  await expect(page.getByText('交互式叙事酒馆')).toBeVisible()

  await page.getByRole('button', { name: '余烬边境' }).click()
  await page.getByPlaceholder('输入或生成...').fill(nickname)
  await page.getByRole('button', { name: '手动输入' }).click()
  await page.getByPlaceholder('描述你的角色背景、性格、外貌等...').fill('边境骑士，习惯在黎明前检查旧剑，寻找失踪兄长的线索。')
  await page.getByRole('button', { name: /下一步/ }).click()
  await expect(page.getByText('逆天改命')).toBeVisible()
  await page.getByPlaceholder('如：骑士').fill('边境骑士')
  await page.getByRole('button', { name: /开启征程/ }).click()
  await waitForRound(page, 1)
  await assertResponsiveState(page, testInfo, '02-opening')

  await expect(page.getByLabel('模型档位')).toHaveValue('STANDARD_LOCAL')
  await page.getByLabel('模型档位').selectOption('FAST_LOCAL')
  await expect(page.getByLabel('模型档位')).toHaveValue('FAST_LOCAL')
  const playerToken = await playerAccessToken(request, email, password)
  const playerHeaders = { Authorization: `Bearer ${playerToken}` }
  const adventuresAfterSwitch = await (await request.get(`${apiUrl}/api/v1/adventures`, {
    headers: playerHeaders,
  })).json() as Envelope<Array<{ adventureId: string }>>
  const adventureId = adventuresAfterSwitch.data?.[0]?.adventureId
  expect(adventureId).toBeTruthy()
  const staleProfileChange = await request.patch(`${apiUrl}/api/v1/adventures/${adventureId}/model-profile`, {
    headers: playerHeaders,
    data: { modelProfileCode: 'STANDARD_LOCAL', expectedVersion: 1 },
  })
  expect(staleProfileChange.status()).toBe(409)
  await page.reload()
  await waitForRound(page, 1)
  await expect(page.getByLabel('模型档位')).toHaveValue('FAST_LOCAL')

  await activateScenario(request, adminToken, 'FAKE_LLM_FALLBACK', accountId!)
  await page.getByRole('button', { name: 'Read the letter' }).click()
  await waitForRound(page, 2)

  expectedScenarioErrors.add('Narrative model failed')
  await runFailedIntentScenario(page, request, adminToken, accountId!, 'FAKE_LLM_FAILURE', 'Narrative model failed')

  const quotaRound = await currentRound(page)
  await adjustGenerationQuota(request, adminToken, accountId!, -100_000)
  await page.getByRole('button', { name: 'Read the letter' }).click()
  await expect(page.getByRole('alert')).toContainText('当前额度不足')
  await expect(page.getByRole('button', { name: '刷新额度' })).toBeVisible()
  await adjustGenerationQuota(request, adminToken, accountId!, 100_000)
  await page.getByRole('button', { name: '刷新额度' }).click()
  await page.getByRole('button', { name: '重试' }).click()
  await waitForRound(page, quotaRound + 1)

  await activateScenario(request, adminToken, 'GENERATION_CANCEL_PENDING', accountId!)
  const cancelRound = await currentRound(page)
  await submitFreeText(page, '先停下来确认这条道路是否安全')
  await expect(page.getByRole('button', { name: '停止' })).toBeVisible()
  await page.reload()
  await expect(page.getByRole('button', { name: '停止' })).toBeVisible()
  await page.getByRole('button', { name: '停止' }).click()
  await waitForRound(page, cancelRound)
  await expect(page.getByTestId('generation-overlay')).toBeHidden()

  await activateScenario(request, adminToken, 'GENERATION_DISCONNECT', accountId!, { delayMs: '1200' })
  await submitFreeText(page, '沿着余烬留下的痕迹寻找线索')
  await expect(page.getByRole('button', { name: '停止' })).toBeVisible()
  await page.reload()
  await waitForRound(page, cancelRound + 1)
  await expect(page.getByTestId('adventure-event')).toBeVisible()
  await assertResponsiveState(page, testInfo, '03-event-after-recovery')

  expectedScenarioErrors.add('Narrative proposal did not satisfy the pinned Adventure Rules')
  await runFailedIntentScenario(
    page, request, adminToken, accountId!, 'FAKE_LLM_MALFORMED',
    'Narrative proposal did not satisfy the pinned Adventure Rules',
  )
  await runFailedIntentScenario(
    page, request, adminToken, accountId!, 'FAKE_LLM_EMPTY',
    'Narrative proposal did not satisfy the pinned Adventure Rules',
  )
  const saveAndExitRound = await currentRound(page)

  if (testInfo.project.use.hasTouch) {
    const original = page.viewportSize()!
    await page.getByLabel('自由行动').focus()
    await page.setViewportSize({ width: original.width, height: Math.max(480, original.height - 260) })
    await expect(page.getByLabel('自由行动')).toBeInViewport()
    await page.setViewportSize(original)
  }

  await page.getByRole('button', { name: /Save & Exit/ }).click()
  await expect(page.getByRole('button', { name: '继续冒险' })).toBeVisible()
  await page.getByRole('button', { name: '继续冒险' }).click()
  await waitForRound(page, saveAndExitRound)

  for (let safety = 0; safety < 12; safety += 1) {
    if (await page.getByTestId('endgame-view').isVisible().catch(() => false)) break
    const currentText = await page.getByTestId('adventure-round').innerText()
    const currentRound = Number(currentText.match(/\d+/)?.[0])
    await page.getByRole('button', { name: 'Read the letter' }).click()
    await expect.poll(async () => {
      if (await page.getByTestId('endgame-view').isVisible().catch(() => false)) return 'ended'
      return await page.getByTestId('adventure-round').innerText()
    }).not.toBe(currentText)
    if (!Number.isFinite(currentRound)) throw new Error(`Invalid round label: ${currentText}`)
  }

  await expect(page.getByTestId('endgame-view')).toBeVisible()
  await expect(page.getByRole('heading', { name: '冒险结束' })).toBeVisible()
  await assertResponsiveState(page, testInfo, '04-ending')

  await page.getByRole('button', { name: '退出登录' }).first().click()
  await expect(page.getByRole('heading', { name: '进入叙事酒馆' })).toBeVisible()
  expect(browserErrors).toEqual([])
})
