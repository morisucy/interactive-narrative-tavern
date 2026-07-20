import { expect, test, type Locator, type Page } from '@playwright/test'

const envelope = (data: unknown) => ({ code: 'SUCCESS', message: 'ok', data, traceId: 'trace-admin-e2e' })

async function installApi(page: Page, permissionCodes = [
  'account.read', 'account.support.manage', 'access.role.assign', 'adventure.read', 'feature.manage',
  'quota.plan.read', 'quota.plan.create', 'quota.plan.validate', 'quota.plan.activate',
  'quota.plan.retire', 'quota.plan.reactivate', 'quota.assignment.read',
  'quota.assignment.create', 'quota.assignment.migrate',
  'generation.config.read', 'provider-route.read', 'generation.attempt.diagnostics.read',
  'model-profile.create', 'model-profile.validate', 'model-profile.activate',
  'model-profile.retire', 'model-profile.reactivate', 'generation-policy.create',
  'generation-policy.validate', 'generation-policy.activate', 'generation-policy.retire',
  'generation-policy.reactivate',
]) {
  await page.route('**/api/v1/**', async route => {
    const request = route.request()
    const path = new URL(request.url()).pathname
    let data: unknown
    if (path === '/api/v1/auth/refresh') {
      data = {
        accessToken: 'admin-e2e-token',
        account: { accountId: 'account-admin', email: 'admin@example.com', nickname: '管理员', status: 'ACTIVE' },
        capabilities: {
          roles: ['ADMIN'],
          permissionCodes,
          featureFlags: { 'admin.portal': true }, enabledFeatures: ['admin.portal'],
          menus: [
            { clientApplicationCode: 'ADMIN_CONSOLE', code: 'accounts', name: '玩家支持', path: '/player-support/accounts' },
            { clientApplicationCode: 'ADMIN_CONSOLE', code: 'adventures', name: '冒险诊断', path: '/player-support/adventures' },
            { clientApplicationCode: 'ADMIN_CONSOLE', code: 'access-control', name: '访问与功能', path: '/access-control' },
            { clientApplicationCode: 'ADMIN_CONSOLE', code: 'quota-governance', name: '配额方案治理', path: '/quota-governance' },
            { clientApplicationCode: 'ADMIN_CONSOLE', code: 'generation-governance', name: '生成治理', path: '/generation-governance' },
          ],
        },
      }
    } else if (path === '/api/v1/admin/accounts' && request.method() === 'GET') {
      data = { items: [{ accountId: 'account-player', email: 'player@example.com', nickname: '玩家甲', status: 'ACTIVE', roles: ['USER'], createdAt: '2026-07-20T00:00:00Z' }], total: 1, page: 1, limit: 20 }
    } else if (path.endsWith('/sessions')) {
      data = [{ sessionId: 'auth-session-1', status: 'ACTIVE', ipAddress: '127.0.0.1', userAgent: 'Chrome', createdAt: '2026-07-20T00:00:00Z', lastActiveAt: '2026-07-20T01:00:00Z', expiresAt: '2026-07-21T00:00:00Z' }]
    } else if (path.endsWith('/features') && request.method() === 'GET') {
      data = [{ code: 'gameplay.custom-world', name: '自定义世界', category: 'GAMEPLAY', defaultEnabled: false, explicitAssignment: null, enabled: false }]
    } else if (path.includes('/features/') && request.method() === 'PUT') {
      data = { code: 'gameplay.custom-world', name: '自定义世界', category: 'GAMEPLAY', defaultEnabled: false, explicitAssignment: true, enabled: true }
    } else if (path === '/api/v1/admin/access/catalog') {
      data = {
        roles: [{ code: 'SUPPORT_CUSTOM', name: '支持专员', description: 'Support', isSystem: false, assignmentCount: 1, permissionCodes: ['account.read'], menuIds: ['menu-accounts'] }],
        permissions: [{ code: 'account.read', name: '读取账号', module: 'USER' }, { code: 'feature.manage', name: '管理功能', module: 'USER' }],
        templates: [{ code: 'SUPPORT', name: '玩家支持', description: '支持起点', permissionCodes: ['account.read'], menuIds: ['menu-accounts'] }],
        menus: [{ id: 'menu-accounts', clientApplicationCode: 'ADMIN_CONSOLE', clientApplicationName: 'Admin Console', code: 'accounts', name: '玩家支持', path: '/player-support/accounts', requiredPermissionCode: 'account.read' }],
      }
    } else if (path === '/api/v1/admin/adventures') {
      data = { items: [{ id: 'adventure-1', accountId: 'account-player', status: 'ACTIVE', version: 3, turnCount: 3, worldRevisionId: 'world-r1', worldType: 'official', worldName: '余烬边境', characterId: 'character-1', characterName: '米拉', characterClass: '游侠', preferredModelProfileCode: 'STANDARD_LOCAL', updatedAt: '2026-07-20T01:00:00Z' }], total: 1, page: 1, limit: 20 }
    } else if (path === '/api/v1/admin/adventures/adventure-1') {
      data = { id: 'adventure-1', accountId: 'account-player', status: 'ACTIVE', version: 3, turnCount: 3, worldRevisionId: 'world-r1', worldType: 'official', worldName: '余烬边境', characterId: 'character-1', characterName: '米拉', characterClass: '游侠', preferredModelProfileCode: 'STANDARD_LOCAL', updatedAt: '2026-07-20T01:00:00Z' }
    } else if (path === '/api/v1/admin/adventures/adventure-older') {
      data = { id: 'adventure-older', accountId: 'account-player', status: 'COMPLETED', version: 8, turnCount: 8, worldRevisionId: 'world-r2', worldType: 'official', worldName: '旧日边境', characterId: 'character-older', characterName: '旧旅者', characterClass: '法师', preferredModelProfileCode: 'STANDARD_LOCAL', updatedAt: '2026-07-19T01:00:00Z' }
    } else if (path === '/api/v1/admin/generation-governance/workspace') {
      data = {
        modelProfileRevisions: [
          { revisionId: 'model-balanced-r2', profileCode: 'BALANCED', profileName: '均衡档位', revisionNo: 2, lifecycle: 'DRAFT', profileKind: 'DEPLOYMENT_REGISTERED', capabilityTier: 'STANDARD', outputContract: 'narrative-json-v1', providerRouteCodes: ['local-primary', 'local-fallback'], maxTokensPerAttempt: 8192, contentHash: 'sha256:model-r2' },
          { revisionId: 'model-balanced-r1', profileCode: 'BALANCED', profileName: '均衡档位', revisionNo: 1, lifecycle: 'ACTIVE', profileKind: 'DEPLOYMENT_REGISTERED', capabilityTier: 'STANDARD', outputContract: 'narrative-json-v1', providerRouteCodes: ['local-primary'], maxTokensPerAttempt: 4096, contentHash: 'sha256:model-r1' },
        ],
        generationPolicyReleases: [
          { releaseId: 'policy-safety-r2', policyCode: 'SAFETY', policyName: '安全策略', releaseNo: 2, lifecycle: 'VALIDATED', worldSchemaVersion: 'intavern.world.v1', outputContract: 'narrative-json-v1', rules: { maxProviderRequests: 2, requiresStructuredOutput: true }, contentHash: 'sha256:policy-r2' },
          { releaseId: 'policy-safety-r1', policyCode: 'SAFETY', policyName: '安全策略', releaseNo: 1, lifecycle: 'ACTIVE', worldSchemaVersion: 'intavern.world.v1', outputContract: 'narrative-json-v1', rules: { maxProviderRequests: 1, requiresStructuredOutput: true }, contentHash: 'sha256:policy-r1' },
        ],
        providerRoutes: [
          { routeCode: 'local-primary', health: 'HEALTHY', recentRequestCount: 24, successCount: 23, failureCount: 1, lastStatus: 'ACCEPTED', lastProviderModel: 'local-model', lastUsedAt: '2026-07-20T01:00:00Z' },
          { routeCode: 'local-fallback', health: 'UNKNOWN', recentRequestCount: 0, successCount: 0, failureCount: 0 },
        ],
      }
    } else if (path === '/api/v1/admin/generation-governance/attempts') {
      data = [{ attemptId: 'generation-attempt-1', adventureId: 'adventure-1', accountId: 'account-player', commandId: 'opening-command-1', kind: 'OPENING', status: 'SUCCEEDED', expectedVersion: 0, modelProfileRevisionId: 'model-balanced-r1', generationPolicyReleaseId: 'policy-safety-r1', providerModel: 'local-model', promptTokens: 12, completionTokens: 18, providerRequestCount: 1, requestTraceId: 'trace-generation-1', createdAt: '2026-07-20T01:00:00Z', completedAt: '2026-07-20T01:00:01Z', durationMs: 1000, job: { status: 'COMPLETED', deliveryCount: 1 }, quota: { reservationStatus: 'SETTLED', reservedTokens: 4096, settledTokens: 30, usageTurnUnits: 1 }, providerRequests: [{ requestNo: 1, modelProfileRevisionId: 'model-balanced-r1', providerRouteCode: 'local-primary', status: 'ACCEPTED', providerModel: 'local-model', promptTokens: 12, completionTokens: 18, durationMs: 880 }] }]
    } else if (path.includes('/api/v1/admin/generation-governance/') && request.method() === 'POST') {
      data = path.includes('generation-policy')
        ? { releaseId: 'policy-safety-r2', policyCode: 'SAFETY', lifecycle: 'ACTIVE' }
        : { revisionId: 'model-balanced-r2', profileCode: 'BALANCED', lifecycle: 'VALIDATED' }
    } else if (path.endsWith('/attempts') && request.method() === 'GET') {
      data = [{ attemptId: 'attempt-1', commandId: 'command-1', kind: 'CHOICE', status: 'STARTED', expectedVersion: 3, modelProfileRevisionId: 'model-r1', generationPolicyReleaseId: 'policy-r1', reservationStatus: 'RESERVED', reservedTokens: 1024, providerRequestCount: 1, createdAt: '2026-07-20T01:00:00Z' }]
    } else if (path.endsWith('/turns') && request.method() === 'GET') {
      data = [{ turnId: 'turn-3', generationAttemptId: 'attempt-0', turnNo: 3, actionType: 'CHOICE', promptVersion: 'prompt-r3', ruleVersion: 'rules-r2', eventOccurred: true, createdAt: '2026-07-20T00:59:00Z' }]
    } else if (path.endsWith('/cancellation')) {
      data = { attemptId: 'attempt-1', commandId: 'command-1', kind: 'CHOICE', status: 'CANCELLED', expectedVersion: 3, reservationStatus: 'RELEASED', reservedTokens: 1024, providerRequestCount: 1, createdAt: '2026-07-20T01:00:00Z', completedAt: '2026-07-20T01:00:01Z' }
    } else if (path === '/api/v1/admin/access/roles') {
      data = { code: 'NEW_SUPPORT', name: '新支持角色', isSystem: false, assignmentCount: 0, permissionCodes: ['account.read'], menuIds: ['menu-accounts'] }
    } else if (path === '/api/v1/admin/quota-governance/plans' && request.method() === 'GET') {
      data = [
        { revisionId: 'quota-free-r2', planCode: 'FREE', planName: '基础免费版', revisionNo: 2, lifecycle: 'DRAFT', dailyTurnLimit: 40, dailyTokenLimit: 140000, maxCharacterCount: 3, maxActiveAdventureCount: 6, canUploadCustomWorld: false, eligibleModelProfileCodes: ['STANDARD_LOCAL'], limits: [{ metric: 'GENERATION_COUNT', windowUnit: 'DAY', windowSize: 1, limitAmount: 40 }, { metric: 'GENERATION_COUNT', windowUnit: 'WEEK', windowSize: 1, limitAmount: 200 }, { metric: 'TOKEN_COUNT', windowUnit: 'DAY', windowSize: 1, limitAmount: 140000 }, { metric: 'CONCURRENT_ATTEMPTS', windowUnit: 'CONCURRENT', windowSize: 1, limitAmount: 2 }], assignmentCount: 0, contentHash: 'sha256:free-r2' },
        { revisionId: 'quota-free-r1', planCode: 'FREE', planName: '基础免费版', revisionNo: 1, lifecycle: 'ACTIVE', dailyTurnLimit: 30, dailyTokenLimit: 120000, maxCharacterCount: 2, maxActiveAdventureCount: 5, canUploadCustomWorld: false, eligibleModelProfileCodes: ['STANDARD_LOCAL'], limits: [{ metric: 'GENERATION_COUNT', windowUnit: 'DAY', windowSize: 1, limitAmount: 30 }, { metric: 'TOKEN_COUNT', windowUnit: 'DAY', windowSize: 1, limitAmount: 120000 }, { metric: 'CONCURRENT_ATTEMPTS', windowUnit: 'CONCURRENT', windowSize: 1, limitAmount: 1 }], assignmentCount: 18, contentHash: 'sha256:free-r1' },
      ]
    } else if (path === '/api/v1/admin/quota-governance/accounts/account-player/assignments' && request.method() === 'GET') {
      data = [{ assignmentId: 'assignment-1', accountId: 'account-player', quotaPlanRevisionId: 'quota-free-r1', planCode: 'FREE', planName: '基础免费版', revisionNo: 1, assignmentSource: 'SYSTEM', effectiveFrom: '2026-07-01T00:00:00Z' }]
    } else if (path.includes('/api/v1/admin/quota-governance/revisions/') && request.method() === 'POST') {
      data = { revisionId: 'quota-free-r2', planCode: 'FREE', planName: '基础免费版', revisionNo: 2, lifecycle: 'VALIDATED' }
    } else if (path.endsWith('/migrations') || path.endsWith('/assignments')) {
      data = { assignmentId: 'assignment-scheduled', accountId: 'account-player', quotaPlanRevisionId: 'quota-free-r1', planCode: 'FREE', planName: '基础免费版', revisionNo: 1, assignmentSource: 'ADMIN', effectiveFrom: '2030-01-01T00:00:00Z' }
    } else {
      data = {}
    }
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(envelope(data)) })
  })
}

async function navigate(page: Page, label: string) {
  const open = page.getByRole('button', { name: '打开导航' })
  if (await open.isVisible()) await open.click()
  await page.getByRole('link', { name: label }).click()
}

async function expectAnyVisible(locator: Locator) {
  await expect.poll(async () => {
    const matches = await locator.all()
    return (await Promise.all(matches.map(match => match.isVisible()))).some(Boolean)
  }).toBe(true)
}

async function clickVisible(locator: Locator) {
  for (const match of await locator.all()) {
    if (await match.isVisible()) {
      await match.click()
      return
    }
  }
  throw new Error('No visible matching control')
}

async function fillVisible(locator: Locator, value: string) {
  for (const match of await locator.all()) {
    if (await match.isVisible()) {
      await match.fill(value)
      return
    }
  }
  throw new Error('No visible matching input')
}

test.beforeEach(async ({ page }) => {
  await installApi(page)
  page.on('dialog', dialog => dialog.accept('E2E verified reason'))
})

test('Player Support, Access and Adventure diagnostics remain usable', async ({ page }) => {
  await page.goto('./')
  await expect(page.getByRole('heading', { name: '玩家支持' })).toBeVisible()
  await page.getByRole('button', { name: '认证会话' }).click()
  await expect(page).toHaveURL(/\/player-support\/accounts\/account-player\/sessions$/)
  await expect(page.getByText('auth-session-1')).toBeVisible()
  await page.getByRole('button', { name: '功能' }).click()
  await expect(page).toHaveURL(/\/player-support\/accounts\/account-player\/features$/)
  await expect(page.getByText('自定义世界')).toBeVisible()

  await navigate(page, '访问与功能')
  await expect(page.getByRole('heading', { name: '访问与功能' })).toBeVisible()
  await expect(page.getByText('SUPPORT_CUSTOM')).toBeVisible()
  await expect(page.getByText('Admin Console')).toBeVisible()

  await navigate(page, '冒险诊断')
  await expect(page.getByRole('heading', { name: '冒险诊断' })).toBeVisible()
  await expectAnyVisible(page.getByText('米拉'))
  await clickVisible(page.getByRole('button', { name: /诊断|查看诊断/ }))
  await expect(page).toHaveURL(/\/player-support\/adventures\/adventure-1\/attempts$/)
  await expect(page.getByText('生成尝试诊断')).toBeVisible()
  await expectAnyVisible(page.getByText('STARTED'))
  await expectAnyVisible(page.getByRole('button', { name: /取消/ }))
  await page.getByRole('tab', { name: 'Turn' }).click()
  await expect(page).toHaveURL(/\/player-support\/adventures\/adventure-1\/turns$/)
  await expect(page.getByText('Turn 账本')).toBeVisible()
  await expectAnyVisible(page.getByText('prompt-r3'))
  await expectAnyVisible(page.getByText('已发生'))
  await page.getByRole('tab', { name: 'Character' }).click()
  await expect(page).toHaveURL(/\/player-support\/adventures\/adventure-1\/character$/)
  await expectAnyVisible(page.getByText('character-1'))

  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  expect(overflow).toBeLessThanOrEqual(1)
})

test('Account diagnostic deep links enforce their own workspace permissions', async ({ page }) => {
  await page.unroute('**/api/v1/**')
  await installApi(page, ['account.read'])

  await page.goto('./player-support/accounts/account-player/sessions')
  await expect(page.getByText('当前账号没有访问此工作区所需的权限。')).toBeVisible()
  await expect(page.getByText('auth-session-1')).toHaveCount(0)

  await page.goto('./player-support/accounts/account-player/features')
  await expect(page.getByText('当前账号没有访问此工作区所需的权限。')).toBeVisible()
  await expect(page.getByText('自定义世界')).toHaveCount(0)
})

test('Adventure diagnostic deep link resolves an entity outside the first page', async ({ page }) => {
  await page.goto('./player-support/adventures/adventure-older/turns')

  await expectAnyVisible(page.getByText('旧旅者'))
  await expect(page.getByText('Turn 账本')).toBeVisible()
  await expectAnyVisible(page.getByText('prompt-r3'))
})

test('Quota Governance keeps comparison and publish operations visible', async ({ page }) => {
  await page.goto('./')
  await navigate(page, '配额方案治理')

  await expect(page.getByRole('heading', { name: '配额方案治理' })).toBeVisible()
  await clickVisible(page.getByLabel('对比 quota-free-r2'))
  await clickVisible(page.getByLabel('对比 quota-free-r1'))
  await expect(page.getByRole('heading', { name: '版本对比' })).toBeVisible()
  await expectAnyVisible(page.getByText('sha256:free-r2'))
  await expectAnyVisible(page.getByText('限额 · GENERATION_COUNT · 1 WEEK'))

  await fillVisible(page.getByLabel('quota-free-r2 操作原因'), 'E2E quota validation')
  await clickVisible(page.getByRole('button', { name: '校验' }))
  await expect(page.getByRole('heading', { name: '账号分配与迁移' })).toBeVisible()
  await expectAnyVisible(page.getByText('SYSTEM'))
  await expectAnyVisible(page.getByRole('button', { name: '安排迁移' }))

  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  expect(overflow).toBeLessThanOrEqual(1)
})

test('Generation Governance keeps publish, comparison, route and diagnostic workflows visible', async ({ page }) => {
  await page.goto('./')
  await navigate(page, '生成治理')

  await expect(page.getByRole('heading', { name: '生成治理' })).toBeVisible()
  await clickVisible(page.getByLabel('对比 model-balanced-r2'))
  await clickVisible(page.getByLabel('对比 model-balanced-r1'))
  await expect(page.getByRole('heading', { name: '档位版本对比' })).toBeVisible()
  await expectAnyVisible(page.getByText('sha256:model-r2'))
  await fillVisible(page.getByLabel('model-balanced-r2 操作原因'), 'E2E model validation')
  await clickVisible(page.getByRole('button', { name: '校验' }))

  await page.getByRole('tab', { name: '生成策略' }).click()
  await clickVisible(page.getByLabel('对比 policy-safety-r2'))
  await clickVisible(page.getByLabel('对比 policy-safety-r1'))
  await expect(page.getByRole('heading', { name: '策略版本对比' })).toBeVisible()
  await fillVisible(page.getByLabel('policy-safety-r2 操作原因'), 'E2E policy activation')
  await clickVisible(page.getByRole('button', { name: '激活' }))

  await page.getByRole('tab', { name: '路由健康' }).click()
  await expectAnyVisible(page.getByText('local-primary'))
  await expectAnyVisible(page.getByText('HEALTHY'))

  await page.getByRole('tab', { name: '尝试诊断' }).click()
  await expectAnyVisible(page.getByText('opening-command-1'))
  await clickVisible(page.getByText('opening-command-1'))
  await expectAnyVisible(page.getByText('trace-generation-1'))
  await expectAnyVisible(page.getByText('ACCEPTED'))

  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
  expect(overflow).toBeLessThanOrEqual(1)
})
