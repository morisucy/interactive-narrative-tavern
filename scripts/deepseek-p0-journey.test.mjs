import assert from 'node:assert/strict'
import { execFile } from 'node:child_process'
import { once } from 'node:events'
import http from 'node:http'
import process from 'node:process'
import test from 'node:test'
import { promisify } from 'node:util'

const execFileAsync = promisify(execFile)
const root = new URL('..', import.meta.url).pathname.replace(/\/$/, '')
const fakeKey = 'unit-test-deepseek-key'

function journeyEnv(overrides = {}) {
  const env = { ...process.env }
  delete env.API_BASE_URL
  delete env.DEEPSEEK_API_KEY
  delete env.DEEPSEEK_BASE_URL
  delete env.DEEPSEEK_MODEL
  delete env.DEEPSEEK_P0_ADMIN_EMAIL
  delete env.DEEPSEEK_P0_ADMIN_PASSWORD
  delete env.DEEPSEEK_P0_EXECUTE
  delete env.DEEPSEEK_P0_REQUEST_TIMEOUT_MS
  delete env.DEEPSEEK_P0_TESTER_EMAIL
  delete env.DEEPSEEK_P0_TESTER_PASSWORD
  delete env.DEEPSEEK_P0_WORLD_CODE
  return { ...env, ...overrides }
}

async function readJson(request) {
  let raw = ''
  for await (const chunk of request) raw += chunk
  return raw ? JSON.parse(raw) : null
}

function sendJson(response, status, data) {
  response.writeHead(status, { 'content-type': 'application/json' })
  response.end(JSON.stringify({ data }))
}

async function startJourneyServer({
  invalidOpening = false,
  openingNarrative = null,
  openingRequestHangs = false,
  adventureCreationResponseLost = false,
  adventureRecoveryNotFoundResponses = 0,
  loginRedirectUrl = null,
  failProviderCleanup = false,
  providerCleanupConflict = false,
  failSessionCleanup = false,
  providerConfigurationResponseLost = false,
  providerCleanupNotFoundResponses = 0,
  cancellationNotFoundResponses = 0,
  cancellationStatus = 'CANCELLED',
  failAttemptCancellation = false,
  probeRevisionId = null,
} = {}) {
  const events = []
  let adminLoginCount = 0
  let usageCount = 0
  let configuredRevisionId = null
  let providerCleanupCount = 0
  let cancellationCount = 0
  let adventureRecoveryCount = 0
  let createdAdventureId = null
  const server = http.createServer(async (request, response) => {
    try {
      const url = new URL(request.url ?? '/', 'http://127.0.0.1')
      const body = await readJson(request)
      events.push({ method: request.method, path: url.pathname, query: url.searchParams, body, auth: request.headers.authorization })

      if (request.method === 'GET' && url.pathname === '/api/health') {
        sendJson(response, 200, { service: 'interactive-narrative-tavern-java-api' })
        return
      }
      if (request.method === 'POST' && url.pathname === '/api/v1/auth/login') {
        if (loginRedirectUrl) {
          response.writeHead(307, { location: loginRedirectUrl })
          response.end()
          return
        }
        if (body.email === 'admin@example.com') {
          adminLoginCount += 1
          sendJson(response, 200, {
            accessToken: adminLoginCount === 1 ? 'admin-before-fixture' : 'admin-after-fixture',
            account: { accountId: 'admin-account' },
          })
          return
        }
        assert.equal(body.email, 'tester@example.com')
        sendJson(response, 200, {
          accessToken: 'tester-token',
          account: { accountId: 'actual-tester-account-id' },
        })
        return
      }
      if (request.method === 'POST' && url.pathname === '/api/v1/admin/test-console/fixtures/M1_ACTIVE') {
        assert.equal(request.headers.authorization, 'Bearer admin-before-fixture')
        sendJson(response, 200, { fixtureCode: 'M1_ACTIVE' })
        return
      }
      if (request.method === 'PUT' && url.pathname === '/api/v1/admin/test-console/ephemeral-provider') {
        assert.equal(request.headers.authorization, 'Bearer admin-after-fixture')
        assert.match(body.revisionId, /^test-ephemeral-[0-9a-f-]{36}$/)
        configuredRevisionId = body.revisionId
        assert.deepEqual(body, {
          scope: 'actual-tester-account-id',
          baseUrl: 'https://api.deepseek.com',
          model: 'deepseek-chat',
          apiKey: fakeKey,
          ttlSeconds: 900,
          revisionId: configuredRevisionId,
        })
        if (providerConfigurationResponseLost) {
          response.socket?.destroy()
          return
        }
        sendJson(response, 200, { revisionId: configuredRevisionId })
        return
      }
      if (request.method === 'POST' && url.pathname === '/api/v1/admin/test-console/ephemeral-provider/probe') {
        assert.equal(url.searchParams.get('scope'), 'actual-tester-account-id')
        sendJson(response, 200, {
          revisionId: probeRevisionId ?? configuredRevisionId,
          providerStatus: 200,
          latencyMs: 1,
        })
        return
      }
      if (request.method === 'GET' && url.pathname === '/api/v1/account/me/usage') {
        usageCount += 1
        sendJson(response, 200, usageCount === 1
          ? { turnCount: 7, promptTokens: 100, completionTokens: 40, date: '2026-07-22' }
          : { turnCount: 10, promptTokens: 220, completionTokens: 100, date: '2026-07-22' })
        return
      }
      if (request.method === 'GET' && url.pathname === '/api/v1/adventures/options') {
        sendJson(response, 200, [{
          worldRevisionId: 'world-neon-r1',
          worldCode: 'NEON_ABYSS',
          modelProfiles: [{ code: 'STANDARD_LOCAL' }, { code: 'FAST_LOCAL' }],
          attributes: [{ id: 'hp', initialValue: 3 }, { id: 'credits', initialValue: 2 }],
        }])
        return
      }
      if (request.method === 'POST' && url.pathname === '/api/v1/adventures') {
        assert.equal(request.headers.authorization, 'Bearer tester-token')
        assert.match(body.adventureId, /^[0-9a-f-]{36}$/)
        createdAdventureId = body.adventureId
        assert.equal(body.worldRevisionId, 'world-neon-r1')
        assert.equal(body.modelProfileCode, 'STANDARD_LOCAL')
        assert.deepEqual(body.character.attributes, { hp: 3, credits: 2 })
        assert.deepEqual(body.character.talentIds, [])
        if (adventureCreationResponseLost) {
          response.socket?.destroy()
          return
        }
        sendJson(response, 200, { adventureId: createdAdventureId, version: 0 })
        return
      }
      if (request.method === 'GET'
        && createdAdventureId
        && url.pathname === `/api/v1/adventures/${createdAdventureId}`) {
        adventureRecoveryCount += 1
        if (adventureRecoveryCount <= adventureRecoveryNotFoundResponses) {
          sendJson(response, 404, { code: 'NOT_FOUND' })
          return
        }
        sendJson(response, 200, { adventureId: createdAdventureId, version: 0 })
        return
      }
      if (request.method === 'POST'
        && createdAdventureId
        && url.pathname === `/api/v1/adventures/${createdAdventureId}/opening-attempts`) {
        assert.equal(body.expectedVersion, 0)
        assert.match(body.commandId, /^p0-deepseek-opening-[0-9a-f-]{36}$/)
        if (openingRequestHangs) return
        sendJson(response, 200, attempt(
          openingNarrative ?? (invalidOpening
            ? '这'.repeat(121)
            : '雨夜里，合成旅人抵达废弃诊所，门后的应急灯正忽明忽暗。'),
          '观察入口',
          'choice-1',
          1,
        ))
        return
      }
      if (request.method === 'POST'
        && createdAdventureId
        && url.pathname === `/api/v1/adventures/${createdAdventureId}/intents`
        && body.choiceId) {
        assert.equal(body.expectedVersion, 1)
        assert.equal(body.choiceId, 'choice-1')
        assert.match(body.commandId, /^p0-deepseek-choice-[0-9a-f-]{36}$/)
        sendJson(response, 200, attempt(
          '门后传来轻微的机械声，走廊尽头亮起一盏微弱的红灯。',
          '保持安静',
          'choice-2',
          2,
        ))
        return
      }
      if (request.method === 'POST'
        && createdAdventureId
        && url.pathname === `/api/v1/adventures/${createdAdventureId}/intents`
        && body.freeText) {
        assert.equal(body.expectedVersion, 2)
        assert.equal(body.freeText, '观察四周并等待。')
        assert.match(body.commandId, /^p0-deepseek-free-text-[0-9a-f-]{36}$/)
        sendJson(response, 200, attempt(
          '旅人安静观察四周，走廊暂时没有新的动静，远处仍有雨声。',
          '继续等待',
          'choice-3',
          3,
        ))
        return
      }
      if (request.method === 'POST'
        && createdAdventureId
        && url.pathname.startsWith(`/api/v1/adventures/${createdAdventureId}/attempts/by-command/`)
        && url.pathname.endsWith('/cancellation')) {
        cancellationCount += 1
        if (failAttemptCancellation) {
          sendJson(response, 500, { code: 'CANCELLATION_FAILED' })
          return
        }
        if (cancellationCount <= cancellationNotFoundResponses) {
          sendJson(response, 404, { code: 'NOT_FOUND' })
          return
        }
        sendJson(response, 200, { status: cancellationStatus })
        return
      }
      if (request.method === 'DELETE' && url.pathname === '/api/v1/admin/test-console/ephemeral-provider') {
        assert.equal(url.searchParams.get('scope'), 'actual-tester-account-id')
        assert.equal(url.searchParams.get('revisionId'), configuredRevisionId)
        assert.equal(request.headers.authorization, 'Bearer admin-after-fixture')
        providerCleanupCount += 1
        if (providerCleanupCount <= providerCleanupNotFoundResponses) {
          sendJson(response, 404, { code: 'NOT_FOUND' })
          return
        }
        if (providerCleanupConflict) {
          sendJson(response, 409, { code: 'REVISION_CONFLICT' })
          return
        }
        if (failProviderCleanup) {
          sendJson(response, 500, { code: 'PROVIDER_CLEANUP_FAILED' })
          return
        }
        sendJson(response, 200, { disabled: true })
        return
      }
      if (request.method === 'POST' && url.pathname === '/api/v1/auth/logout') {
        if (failSessionCleanup) {
          sendJson(response, 500, { code: 'SESSION_CLEANUP_FAILED' })
          return
        }
        sendJson(response, 200, { ok: true })
        return
      }
      sendJson(response, 404, { code: 'UNEXPECTED_TEST_ROUTE' })
    } catch (error) {
      response.writeHead(500, { 'content-type': 'application/json' })
      response.end(JSON.stringify({ error: { code: 'TEST_SERVER_ASSERTION' } }))
    }
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0
  return { server, events, apiUrl: `http://127.0.0.1:${port}` }
}

async function startRedirectSink() {
  const events = []
  const server = http.createServer(async (request, response) => {
    await readJson(request)
    events.push({ method: request.method, path: request.url })
    sendJson(response, 200, {
      accessToken: 'redirected-admin-token',
      account: { accountId: 'redirected-admin-account' },
    })
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0
  return { server, events, url: `http://127.0.0.1:${port}/captured-login` }
}

function attempt(narrative, choiceText, choiceId, version) {
  return {
    status: 'SUCCEEDED',
    adventure: {
      version,
      snapshot: {
        narrative,
        choices: [{ choiceId, text: choiceText }],
      },
    },
  }
}

async function close(server) {
  await new Promise(resolve => server.close(resolve))
}

test('DeepSeek P0 journey is inert by default', async () => {
  const { server, events, apiUrl } = await startJourneyServer()
  try {
    const result = await execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
      cwd: root,
      env: journeyEnv({ API_BASE_URL: apiUrl }),
    })
    assert.deepEqual(JSON.parse(result.stdout), { status: 'NOT_RUN' })
    assert.deepEqual(events, [])
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 journey rejects non-loopback APIs and any provider base override', async () => {
  await assert.rejects(
    execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
      cwd: root,
      env: journeyEnv({
        DEEPSEEK_P0_EXECUTE: 'true',
        DEEPSEEK_API_KEY: fakeKey,
        API_BASE_URL: 'https://remote.example',
      }),
    }),
    error => /HTTP loopback origin/.test(error.stderr) && !error.stderr.includes(fakeKey),
  )
  await assert.rejects(
    execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
      cwd: root,
      env: journeyEnv({
        DEEPSEEK_P0_EXECUTE: 'true',
        DEEPSEEK_API_KEY: fakeKey,
        API_BASE_URL: 'http://127.0.0.1:1',
        DEEPSEEK_BASE_URL: 'https://api.deepseek.com.evil.example',
      }),
    }),
    error => /must be exactly https:\/\/api\.deepseek\.com/.test(error.stderr)
      && !error.stderr.includes(fakeKey),
  )
})

test('DeepSeek P0 journey refuses local HTTP redirects before sending login credentials', async () => {
  const sink = await startRedirectSink()
  const journey = await startJourneyServer({ loginRedirectUrl: sink.url })
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
        cwd: root,
        env: journeyEnv({
          DEEPSEEK_P0_EXECUTE: 'true',
          DEEPSEEK_API_KEY: fakeKey,
          API_BASE_URL: journey.apiUrl,
        }),
      }),
      error => !error.stderr.includes(fakeKey),
    )
    assert.deepEqual(sink.events, [])
  } finally {
    await close(journey.server)
    await close(sink.server)
  }
})

test('DeepSeek P0 journey uses the tester account scope and emits only metrics', async () => {
  const { server, events, apiUrl } = await startJourneyServer()
  try {
    const result = await execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
      cwd: root,
      env: journeyEnv({
        DEEPSEEK_P0_EXECUTE: 'true',
        DEEPSEEK_API_KEY: fakeKey,
        API_BASE_URL: apiUrl,
      }),
    })
    assert.equal(result.stderr, '')
    assert.ok(!result.stdout.includes(fakeKey))
    const report = JSON.parse(result.stdout)
    assert.equal(report.status, 'SUCCEEDED')
    assert.equal(report.probe.status, 200)
    assert.deepEqual(report.attempts.map(item => item.status), ['SUCCEEDED', 'SUCCEEDED', 'SUCCEEDED'])
    assert.deepEqual(report.tokenUsage, { turnCount: 3, promptTokens: 120, completionTokens: 60 })
    assert.deepEqual(Object.keys(report).sort(), ['attempts', 'cleanup', 'probe', 'status', 'tokenUsage'])
    assert.ok(!result.stdout.includes('actual-tester-account-id'))
    assert.ok(!result.stdout.includes('雨夜'))

    const adventureId = events.find(event => event.path === '/api/v1/adventures').body.adventureId
    const paths = events.map(event => `${event.method} ${event.path}`)
    assert.deepEqual(paths, [
      'GET /api/health',
      'POST /api/v1/auth/login',
      'POST /api/v1/admin/test-console/fixtures/M1_ACTIVE',
      'POST /api/v1/auth/login',
      'POST /api/v1/auth/login',
      'GET /api/v1/account/me/usage',
      'PUT /api/v1/admin/test-console/ephemeral-provider',
      'POST /api/v1/admin/test-console/ephemeral-provider/probe',
      'GET /api/v1/adventures/options',
      'POST /api/v1/adventures',
      `POST /api/v1/adventures/${adventureId}/opening-attempts`,
      `POST /api/v1/adventures/${adventureId}/intents`,
      `POST /api/v1/adventures/${adventureId}/intents`,
      'GET /api/v1/account/me/usage',
      'DELETE /api/v1/admin/test-console/ephemeral-provider',
      'POST /api/v1/auth/logout',
      'POST /api/v1/auth/logout',
    ])
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 journey recovers a committed Draft when its creation response is lost', async () => {
  const { server, events, apiUrl } = await startJourneyServer({
    adventureCreationResponseLost: true,
    adventureRecoveryNotFoundResponses: 2,
  })
  try {
    const result = await execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
      cwd: root,
      env: journeyEnv({
        DEEPSEEK_P0_EXECUTE: 'true',
        DEEPSEEK_API_KEY: fakeKey,
        API_BASE_URL: apiUrl,
      }),
    })
    assert.equal(JSON.parse(result.stdout).status, 'SUCCEEDED')
    const creation = events.find(event => event.path === '/api/v1/adventures')
    const recovery = events.filter(event => event.method === 'GET'
      && event.path === `/api/v1/adventures/${creation.body.adventureId}`)
    assert.equal(recovery.length, 3)
    assert.equal(events.filter(event => event.method === 'DELETE').length, 1)
    assert.equal(events.filter(event => event.path === '/api/v1/auth/logout').length, 2)
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 journey preserves a lost creation failure when recovery cannot find the Draft', async () => {
  const { server, events, apiUrl } = await startJourneyServer({
    adventureCreationResponseLost: true,
    adventureRecoveryNotFoundResponses: 5,
  })
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
        cwd: root,
        env: journeyEnv({
          DEEPSEEK_P0_EXECUTE: 'true',
          DEEPSEEK_API_KEY: fakeKey,
          API_BASE_URL: apiUrl,
        }),
      }),
      error => /fetch failed/.test(error.stderr)
        && !/Synthetic Adventure creation recovery returned HTTP 404/.test(error.stderr)
        && !error.stderr.includes(fakeKey),
    )
    const creation = events.find(event => event.path === '/api/v1/adventures')
    const recovery = events.filter(event => event.method === 'GET'
      && event.path === `/api/v1/adventures/${creation.body.adventureId}`)
    assert.equal(recovery.length, 5)
    assert.equal(events.some(event => event.path.includes('/cancellation')), false)
    assert.equal(events.filter(event => event.method === 'DELETE').length, 1)
    assert.equal(events.filter(event => event.path === '/api/v1/auth/logout').length, 2)
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 journey removes the Provider and Authentication Sessions after a validation failure', async () => {
  const { server, events, apiUrl } = await startJourneyServer({ invalidOpening: true })
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
        cwd: root,
        env: journeyEnv({
          DEEPSEEK_P0_EXECUTE: 'true',
          DEEPSEEK_API_KEY: fakeKey,
          API_BASE_URL: apiUrl,
        }),
      }),
      error => /narrative length/.test(error.stderr) && !error.stderr.includes(fakeKey),
    )
    assert.equal(events.filter(event => event.method === 'DELETE').length, 1)
    assert.equal(events.filter(event => event.path === '/api/v1/auth/logout').length, 2)
    assert.equal(events.some(event => event.body?.choiceId), false)
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 journey cleans up its predeclared revision when the PUT response is lost', async () => {
  const { server, events, apiUrl } = await startJourneyServer({
    providerConfigurationResponseLost: true,
    providerCleanupNotFoundResponses: 1,
  })
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
        cwd: root,
        env: journeyEnv({
          DEEPSEEK_P0_EXECUTE: 'true',
          DEEPSEEK_API_KEY: fakeKey,
          API_BASE_URL: apiUrl,
        }),
      }),
      error => !error.stderr.includes('OWNERSHIP_UNKNOWN') && !error.stderr.includes(fakeKey),
    )
    const configured = events.find(event => event.method === 'PUT')
    const cleanupEvents = events.filter(event => event.method === 'DELETE')
    assert.equal(cleanupEvents.length, 2)
    assert.equal(cleanupEvents.at(-1).query.get('revisionId'), configured.body.revisionId)
    assert.equal(events.filter(event => event.path === '/api/v1/auth/logout').length, 2)
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 journey does not delete or report a concurrently superseding Provider revision', async () => {
  const { server, apiUrl } = await startJourneyServer({ providerCleanupConflict: true })
  try {
    const result = await execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
      cwd: root,
      env: journeyEnv({
        DEEPSEEK_P0_EXECUTE: 'true',
        DEEPSEEK_API_KEY: fakeKey,
        API_BASE_URL: apiUrl,
      }),
    })
    const report = JSON.parse(result.stdout)
    assert.equal(report.status, 'SUCCEEDED')
    assert.equal(report.cleanup.provider, 'SUPERSEDED')
    assert.equal(report.cleanup.sessions, 'REVOKED')
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 request timeout cancels before Provider and Authentication Session cleanup', async () => {
  const { server, events, apiUrl } = await startJourneyServer({
    openingRequestHangs: true,
    cancellationNotFoundResponses: 2,
  })
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
        cwd: root,
        env: journeyEnv({
          DEEPSEEK_P0_EXECUTE: 'true',
          DEEPSEEK_API_KEY: fakeKey,
          DEEPSEEK_P0_REQUEST_TIMEOUT_MS: '25',
          API_BASE_URL: apiUrl,
        }),
      }),
      error => !error.stderr.includes(fakeKey),
    )
    const paths = events.map(event => `${event.method} ${event.path}`)
    const openingIndex = paths.findIndex(path => path.endsWith('/opening-attempts'))
    const cancellationIndexes = paths
      .map((path, index) => path.includes('/cancellation') ? index : -1)
      .filter(index => index >= 0)
    const providerCleanupIndex = paths.indexOf('DELETE /api/v1/admin/test-console/ephemeral-provider')
    const logoutIndex = paths.indexOf('POST /api/v1/auth/logout')
    assert.ok(openingIndex >= 0)
    assert.equal(cancellationIndexes.length, 3)
    assert.ok(cancellationIndexes.every(index => index > openingIndex && index < providerCleanupIndex))
    assert.ok(providerCleanupIndex < logoutIndex)
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 defers Provider and Authentication Session cleanup when Attempt settlement is unconfirmed', async () => {
  const { server, events, apiUrl } = await startJourneyServer({
    openingRequestHangs: true,
    failAttemptCancellation: true,
  })
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
        cwd: root,
        env: journeyEnv({
          DEEPSEEK_P0_EXECUTE: 'true',
          DEEPSEEK_API_KEY: fakeKey,
          DEEPSEEK_P0_REQUEST_TIMEOUT_MS: '25',
          API_BASE_URL: apiUrl,
        }),
      }),
      error => /cleanup was deferred because no terminal Attempt was confirmed/.test(error.stderr)
        && !error.stderr.includes(fakeKey),
    )
    assert.equal(events.some(event => event.method === 'DELETE'), false)
    assert.equal(events.some(event => event.path === '/api/v1/auth/logout'), false)
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 journey rejects output that misses the short Chinese contract', async () => {
  const { server, events, apiUrl } = await startJourneyServer({
    openingNarrative: 'This response is long enough but contains no Chinese narrative text.',
  })
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
        cwd: root,
        env: journeyEnv({
          DEEPSEEK_P0_EXECUTE: 'true',
          DEEPSEEK_API_KEY: fakeKey,
          API_BASE_URL: apiUrl,
        }),
      }),
      error => /must include Chinese text/.test(error.stderr) && !error.stderr.includes(fakeKey),
    )
    assert.equal(events.some(event => event.body?.choiceId), false)
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 journey rejects a probe for a different provider revision', async () => {
  const { server, events, apiUrl } = await startJourneyServer({
    probeRevisionId: 'different-provider-revision',
  })
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
        cwd: root,
        env: journeyEnv({
          DEEPSEEK_P0_EXECUTE: 'true',
          DEEPSEEK_API_KEY: fakeKey,
          API_BASE_URL: apiUrl,
        }),
      }),
      error => /probe returned an unexpected revision/.test(error.stderr)
        && !error.stderr.includes(fakeKey),
    )
    assert.equal(events.filter(event => event.method === 'DELETE').length, 1)
    assert.equal(events.some(event => event.path === '/api/v1/adventures/options'), false)
    assert.equal(events.filter(event => event.path === '/api/v1/auth/logout').length, 2)
  } finally {
    await close(server)
  }
})

test('DeepSeek P0 journey reports both the primary failure and every cleanup failure', async () => {
  const { server, apiUrl } = await startJourneyServer({
    invalidOpening: true,
    failProviderCleanup: true,
    failSessionCleanup: true,
  })
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/deepseek-p0-journey.mjs'], {
        cwd: root,
        env: journeyEnv({
          DEEPSEEK_P0_EXECUTE: 'true',
          DEEPSEEK_API_KEY: fakeKey,
          API_BASE_URL: apiUrl,
        }),
      }),
      error => /narrative length/.test(error.stderr)
        && /Temporary DeepSeek Provider cleanup returned HTTP 500/.test(error.stderr)
        && /Authentication Session cleanup returned HTTP 500/.test(error.stderr)
        && !error.stderr.includes(fakeKey),
    )
  } finally {
    await close(server)
  }
})
