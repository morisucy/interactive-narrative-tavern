import { expect, test, type Locator, type Page } from '@playwright/test'

const envelope = (data: unknown) => ({ code: 'SUCCESS', message: 'ok', data, traceId: 'trace-admin-e2e' })

async function installApi(page: Page, permissionCodes = ['account.read', 'account.support.manage', 'access.role.assign', 'adventure.read', 'feature.manage']) {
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
    } else if (path.endsWith('/attempts') && request.method() === 'GET') {
      data = [{ attemptId: 'attempt-1', commandId: 'command-1', kind: 'CHOICE', status: 'STARTED', expectedVersion: 3, modelProfileRevisionId: 'model-r1', generationPolicyReleaseId: 'policy-r1', reservationStatus: 'RESERVED', reservedTokens: 1024, providerRequestCount: 1, createdAt: '2026-07-20T01:00:00Z' }]
    } else if (path.endsWith('/turns') && request.method() === 'GET') {
      data = [{ turnId: 'turn-3', generationAttemptId: 'attempt-0', turnNo: 3, actionType: 'CHOICE', promptVersion: 'prompt-r3', ruleVersion: 'rules-r2', eventOccurred: true, createdAt: '2026-07-20T00:59:00Z' }]
    } else if (path.endsWith('/cancellation')) {
      data = { attemptId: 'attempt-1', commandId: 'command-1', kind: 'CHOICE', status: 'CANCELLED', expectedVersion: 3, reservationStatus: 'RELEASED', reservedTokens: 1024, providerRequestCount: 1, createdAt: '2026-07-20T01:00:00Z', completedAt: '2026-07-20T01:00:01Z' }
    } else if (path === '/api/v1/admin/access/roles') {
      data = { code: 'NEW_SUPPORT', name: '新支持角色', isSystem: false, assignmentCount: 0, permissionCodes: ['account.read'], menuIds: ['menu-accounts'] }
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
