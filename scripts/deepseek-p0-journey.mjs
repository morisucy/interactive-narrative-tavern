import { randomUUID } from 'node:crypto'
import process from 'node:process'

const EXPECTED_DEEPSEEK_BASE_URL = 'https://api.deepseek.com'
const DEFAULT_API_BASE_URL = 'http://127.0.0.1:3000'
const DEFAULT_MODEL = 'deepseek-chat'
const DEFAULT_WORLD_CODE = 'NEON_ABYSS'
const PROVIDER_TTL_SECONDS = 900

function requireLoopbackApiUrl(value) {
  const url = new URL(value)
  const hostname = url.hostname.replace(/^\[|\]$/g, '')
  if (url.protocol !== 'http:'
    || !['localhost', '127.0.0.1', '::1'].includes(hostname)
    || url.username
    || url.password
    || url.search
    || url.hash
    || (url.pathname !== '/' && url.pathname !== '')) {
    throw new Error('DeepSeek P0 API URL must be an HTTP loopback origin')
  }
  return url.origin
}

function requireDeepSeekBaseUrl(value) {
  if (value !== EXPECTED_DEEPSEEK_BASE_URL) {
    throw new Error(`DeepSeek base URL must be exactly ${EXPECTED_DEEPSEEK_BASE_URL}`)
  }
  const url = new URL(value)
  if (url.protocol !== 'https:'
    || url.hostname !== 'api.deepseek.com'
    || url.port
    || url.username
    || url.password
    || url.pathname !== '/'
    || url.search
    || url.hash) {
    throw new Error(`DeepSeek base URL must be exactly ${EXPECTED_DEEPSEEK_BASE_URL}`)
  }
  return EXPECTED_DEEPSEEK_BASE_URL
}

function requirePositiveNumber(value, name) {
  const parsed = Number(value)
  if (!Number.isFinite(parsed) || parsed < 1) {
    throw new Error(`${name} must be a positive number`)
  }
  return parsed
}

function requireModel(value) {
  if (!/^[A-Za-z0-9._:-]{1,160}$/.test(value)) {
    throw new Error('DEEPSEEK_MODEL is invalid')
  }
  return value
}

function requireAccountScope(value) {
  if (typeof value !== 'string'
    || !/^[A-Za-z0-9:_-]{1,128}$/.test(value)
    || value === 'global'
    || value.startsWith('custom-world:')) {
    throw new Error('Tester login returned an invalid exact Account scope')
  }
  return value
}

function requireProviderRevisionId(value) {
  if (typeof value !== 'string' || !/^[A-Za-z0-9._:-]{1,200}$/.test(value)) {
    throw new Error('Temporary DeepSeek Provider configuration returned an invalid revision')
  }
  return value
}

function requireApiKey() {
  const value = process.env.DEEPSEEK_API_KEY
  if (typeof value !== 'string' || value.trim().length === 0 || value.length > 4096) {
    throw new Error('DEEPSEEK_API_KEY must be set for an explicitly enabled journey')
  }
  return value
}

function safeErrorCode(payload) {
  const value = payload?.error?.code ?? payload?.code
  return typeof value === 'string' && /^[A-Z0-9_:-]{1,80}$/.test(value) ? value : null
}

function authHeaders(accessToken) {
  return accessToken ? { authorization: `Bearer ${accessToken}` } : {}
}

function createApiClient(baseUrl, requestTimeoutMs) {
  return async function request(label, path, { method = 'GET', accessToken, body } = {}) {
    const response = await fetch(`${baseUrl}${path}`, {
      method,
      redirect: 'error',
      headers: {
        accept: 'application/json',
        ...authHeaders(accessToken),
        ...(body === undefined ? {} : { 'content-type': 'application/json' }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(requestTimeoutMs),
    })
    let payload = null
    try {
      payload = await response.json()
    } catch {
      // The operation label and status remain enough for a secret-safe failure.
    }
    if (!response.ok) {
      const code = safeErrorCode(payload)
      throw new Error(`${label} returned HTTP ${response.status}${code ? ` (${code})` : ''}`)
    }
    if (payload === null || !Object.hasOwn(payload, 'data')) {
      throw new Error(`${label} returned an invalid API envelope`)
    }
    return payload.data
  }
}

async function login(request, email, password, label) {
  const result = await request(label, '/api/v1/auth/login', {
    method: 'POST',
    body: { email, password },
  })
  if (typeof result?.accessToken !== 'string' || result.accessToken.length === 0) {
    throw new Error(`${label} returned no access token`)
  }
  return {
    accessToken: result.accessToken,
    accountId: typeof result.account?.accountId === 'string' ? result.account.accountId : null,
  }
}

async function logout(request, accessToken) {
  await request('Authentication Session cleanup', '/api/v1/auth/logout', {
    method: 'POST',
    accessToken,
  })
}

function codePointLength(value) {
  return Array.from(value).length
}

function requireAttempt(result, stage, expectedVersion) {
  if (result?.status !== 'SUCCEEDED') {
    const status = typeof result?.status === 'string' ? result.status : 'MISSING'
    throw new Error(`${stage} status was ${status}, expected SUCCEEDED`)
  }
  const adventure = result.adventure
  if (adventure?.version !== expectedVersion) {
    throw new Error(`${stage} returned an unexpected Adventure version`)
  }
  const narrative = adventure.snapshot?.narrative
  if (typeof narrative !== 'string') {
    throw new Error(`${stage} returned no narrative`)
  }
  const narrativeLength = codePointLength(narrative.trim())
  if (narrativeLength < 20 || narrativeLength > 120) {
    throw new Error(`${stage} narrative length must be between 20 and 120 characters`)
  }
  if (!/\p{Script=Han}/u.test(narrative)) {
    throw new Error(`${stage} narrative must include Chinese text`)
  }
  const choices = adventure.snapshot?.choices
  if (!Array.isArray(choices) || choices.length !== 1) {
    throw new Error(`${stage} must return exactly one choice`)
  }
  const choice = choices[0]
  const choiceText = typeof choice?.text === 'string' ? choice.text.trim() : ''
  const choiceLength = codePointLength(choiceText)
  if (choiceLength < 2 || choiceLength > 20 || typeof choice?.choiceId !== 'string' || !choice.choiceId) {
    throw new Error(`${stage} choice must contain a short text and identifier`)
  }
  if (!/\p{Script=Han}/u.test(choiceText)) {
    throw new Error(`${stage} choice must include Chinese text`)
  }
  return {
    summary: {
      stage,
      status: 'SUCCEEDED',
      narrativeLength,
      choiceCount: 1,
      choiceLength,
    },
    choiceId: choice.choiceId,
    version: adventure.version,
  }
}

function requireUsage(value, label) {
  const fields = ['turnCount', 'promptTokens', 'completionTokens']
  for (const field of fields) {
    if (!Number.isInteger(value?.[field]) || value[field] < 0) {
      throw new Error(`${label} returned invalid token usage`)
    }
  }
  if (typeof value.date !== 'string' || !value.date) {
    throw new Error(`${label} returned no usage date`)
  }
  return value
}

function usageDelta(before, after) {
  if (before.date !== after.date) {
    throw new Error('DeepSeek P0 journey crossed the Account usage date boundary')
  }
  const delta = {
    turnCount: after.turnCount - before.turnCount,
    promptTokens: after.promptTokens - before.promptTokens,
    completionTokens: after.completionTokens - before.completionTokens,
  }
  if (delta.turnCount !== 3 || delta.promptTokens <= 0 || delta.completionTokens <= 0) {
    throw new Error('DeepSeek P0 token usage did not settle for all three Attempts')
  }
  return delta
}

function selectAdventureOption(options, worldCode) {
  if (!Array.isArray(options)) {
    throw new Error('Adventure options response is invalid')
  }
  const option = options.find(candidate => candidate?.worldCode === worldCode)
  if (!option || typeof option.worldRevisionId !== 'string') {
    throw new Error('Requested synthetic-test World is not playable')
  }
  const profiles = Array.isArray(option.modelProfiles) ? option.modelProfiles : []
  const profile = profiles.find(candidate => candidate?.code === 'STANDARD_LOCAL') ?? profiles[0]
  if (typeof profile?.code !== 'string' || !profile.code) {
    throw new Error('Requested synthetic-test World has no eligible Model Profile')
  }
  const attributes = {}
  for (const attribute of option.attributes ?? []) {
    if (typeof attribute?.id !== 'string'
      || !attribute.id
      || !Number.isInteger(attribute.initialValue)
      || Object.hasOwn(attributes, attribute.id)) {
      throw new Error('Requested synthetic-test World has invalid initial Attributes')
    }
    attributes[attribute.id] = attribute.initialValue
  }
  return { option, modelProfileCode: profile.code, attributes }
}

async function runJourney(config) {
  const request = createApiClient(config.apiBaseUrl, config.requestTimeoutMs)
  const cleanup = { provider: 'NOT_CONFIGURED', sessions: 'NOT_CREATED' }
  const cleanupFailures = []
  const activeSessionTokens = []
  let initialAdminToken = null
  let adminToken = null
  let testerScope = null
  let providerRevisionId = null
  let providerConfigurationAttempted = false
  let primaryFailure = null
  let report = null

  try {
    const health = await request('Java API health', '/api/health')
    if (health?.service !== 'interactive-narrative-tavern-java-api') {
      throw new Error('DeepSeek P0 target is not the Java API')
    }

    const initialAdmin = await login(request, config.adminEmail, config.adminPassword, 'Initial Admin login')
    initialAdminToken = initialAdmin.accessToken
    activeSessionTokens.push(initialAdminToken)
    await request('M1_ACTIVE fixture', '/api/v1/admin/test-console/fixtures/M1_ACTIVE', {
      method: 'POST',
      accessToken: initialAdminToken,
    })
    // M1_ACTIVE restores the fixture Accounts and revokes their existing Sessions.
    activeSessionTokens.splice(activeSessionTokens.indexOf(initialAdminToken), 1)
    initialAdminToken = null

    const refreshedAdmin = await login(request, config.adminEmail, config.adminPassword, 'Admin re-login')
    adminToken = refreshedAdmin.accessToken
    activeSessionTokens.push(adminToken)
    const tester = await login(request, config.testerEmail, config.testerPassword, 'Tester login')
    activeSessionTokens.push(tester.accessToken)
    testerScope = requireAccountScope(tester.accountId)

    const usageBefore = requireUsage(await request(
      'Initial Account usage',
      '/api/v1/account/me/usage',
      { accessToken: tester.accessToken },
    ), 'Initial Account usage')

    providerConfigurationAttempted = true
    const configuredProvider = await request(
      'Temporary DeepSeek Provider configuration',
      '/api/v1/admin/test-console/ephemeral-provider',
      {
        method: 'PUT',
        accessToken: adminToken,
        body: {
          scope: testerScope,
          baseUrl: config.deepseekBaseUrl,
          model: config.model,
          apiKey: config.apiKey,
          ttlSeconds: PROVIDER_TTL_SECONDS,
        },
      },
    )
    providerRevisionId = requireProviderRevisionId(configuredProvider?.revisionId)
    cleanup.provider = 'CONFIGURED'
    const probe = await request(
      'Temporary DeepSeek Provider probe',
      `/api/v1/admin/test-console/ephemeral-provider/probe?scope=${encodeURIComponent(testerScope)}`,
      { method: 'POST', accessToken: adminToken },
    )
    if (probe?.revisionId !== providerRevisionId) {
      throw new Error('Temporary DeepSeek Provider probe returned an unexpected revision')
    }
    if (!Number.isInteger(probe?.providerStatus)
      || probe.providerStatus < 200
      || probe.providerStatus >= 300) {
      throw new Error('Temporary DeepSeek Provider probe status was not successful')
    }

    const options = await request('Adventure options', '/api/v1/adventures/options', {
      accessToken: tester.accessToken,
    })
    const selected = selectAdventureOption(options, config.worldCode)
    const draft = await request('Synthetic Adventure creation', '/api/v1/adventures', {
      method: 'POST',
      accessToken: tester.accessToken,
      body: {
        worldRevisionId: selected.option.worldRevisionId,
        modelProfileCode: selected.modelProfileCode,
        character: {
          name: 'P0合成旅人',
          className: '系统观察员',
          bio: '仅用于本地P0连通性测试的合成角色。',
          age: '测试值',
          gender: '未设定',
          personality: '谨慎',
          origin: '合成测试数据',
          attributes: selected.attributes,
          talentIds: [],
        },
      },
    })
    if (typeof draft?.adventureId !== 'string' || !draft.adventureId || draft.version !== 0) {
      throw new Error('Synthetic Adventure creation returned an invalid Draft')
    }

    const opening = requireAttempt(await request(
      'DeepSeek Opening Attempt',
      `/api/v1/adventures/${encodeURIComponent(draft.adventureId)}/opening-attempts`,
      {
        method: 'POST',
        accessToken: tester.accessToken,
        body: { commandId: `p0-deepseek-opening-${randomUUID()}`, expectedVersion: 0 },
      },
    ), 'OPENING', 1)
    const choice = requireAttempt(await request(
      'DeepSeek Choice Attempt',
      `/api/v1/adventures/${encodeURIComponent(draft.adventureId)}/intents`,
      {
        method: 'POST',
        accessToken: tester.accessToken,
        body: {
          commandId: `p0-deepseek-choice-${randomUUID()}`,
          expectedVersion: opening.version,
          choiceId: opening.choiceId,
        },
      },
    ), 'CHOICE', 2)
    const freeText = requireAttempt(await request(
      'DeepSeek FreeText Attempt',
      `/api/v1/adventures/${encodeURIComponent(draft.adventureId)}/intents`,
      {
        method: 'POST',
        accessToken: tester.accessToken,
        body: {
          commandId: `p0-deepseek-free-text-${randomUUID()}`,
          expectedVersion: choice.version,
          freeText: '观察四周并等待。',
        },
      },
    ), 'FREE_TEXT', 3)

    const usageAfter = requireUsage(await request(
      'Final Account usage',
      '/api/v1/account/me/usage',
      { accessToken: tester.accessToken },
    ), 'Final Account usage')
    report = {
      status: 'SUCCEEDED',
      probe: { status: probe.providerStatus },
      attempts: [opening.summary, choice.summary, freeText.summary],
      tokenUsage: usageDelta(usageBefore, usageAfter),
    }
  } catch (error) {
    primaryFailure = error
  } finally {
    if (providerConfigurationAttempted && testerScope && adminToken && providerRevisionId) {
      try {
        await request(
          'Temporary DeepSeek Provider cleanup',
          `/api/v1/admin/test-console/ephemeral-provider?scope=${encodeURIComponent(testerScope)}&revisionId=${encodeURIComponent(providerRevisionId)}`,
          { method: 'DELETE', accessToken: adminToken },
        )
        cleanup.provider = 'DISABLED'
      } catch (error) {
        cleanupFailures.push(error)
        cleanup.provider = 'CLEANUP_FAILED'
      }
    } else if (providerConfigurationAttempted) {
      cleanup.provider = 'OWNERSHIP_UNKNOWN'
      cleanupFailures.push(new Error(
        'Temporary DeepSeek Provider cleanup was not attempted because its ownership revision was not confirmed',
      ))
    }

    const uniqueTokens = [...new Set(activeSessionTokens)].reverse()
    const sessionCleanup = await Promise.allSettled(uniqueTokens.map(token => logout(request, token)))
    if (uniqueTokens.length > 0) {
      cleanup.sessions = sessionCleanup.every(result => result.status === 'fulfilled')
        ? 'REVOKED'
        : 'CLEANUP_FAILED'
    }
    cleanupFailures.push(...sessionCleanup
      .filter(result => result.status === 'rejected')
      .map(result => result.reason))
  }

  if (primaryFailure !== null) {
    if (cleanupFailures.length > 0) {
      throw new Error(
        `DeepSeek P0 journey failed: ${errorMessage(primaryFailure)}; cleanup also failed: ${cleanupFailures
          .map(errorMessage).join('; ')}`,
      )
    }
    throw primaryFailure
  }
  if (cleanupFailures.length > 0) {
    throw new Error(`DeepSeek P0 cleanup failed: ${cleanupFailures.map(errorMessage).join('; ')}`)
  }

  return { ...report, cleanup }
}

function errorMessage(error) {
  return error instanceof Error && error.message ? error.message : 'unknown error'
}

const apiBaseUrl = requireLoopbackApiUrl(process.env.API_BASE_URL ?? DEFAULT_API_BASE_URL)
const deepseekBaseUrl = requireDeepSeekBaseUrl(
  process.env.DEEPSEEK_BASE_URL ?? EXPECTED_DEEPSEEK_BASE_URL,
)
const requestTimeoutMs = requirePositiveNumber(
  process.env.DEEPSEEK_P0_REQUEST_TIMEOUT_MS ?? '45000',
  'DEEPSEEK_P0_REQUEST_TIMEOUT_MS',
)
const model = requireModel(process.env.DEEPSEEK_MODEL ?? DEFAULT_MODEL)

if (process.env.DEEPSEEK_P0_EXECUTE !== 'true') {
  console.log(JSON.stringify({ status: 'NOT_RUN' }))
} else {
  const report = await runJourney({
    apiBaseUrl,
    deepseekBaseUrl,
    requestTimeoutMs,
    model,
    worldCode: process.env.DEEPSEEK_P0_WORLD_CODE ?? DEFAULT_WORLD_CODE,
    apiKey: requireApiKey(),
    adminEmail: process.env.DEEPSEEK_P0_ADMIN_EMAIL ?? 'admin@example.com',
    adminPassword: process.env.DEEPSEEK_P0_ADMIN_PASSWORD ?? 'Admin123456!',
    testerEmail: process.env.DEEPSEEK_P0_TESTER_EMAIL ?? 'tester@example.com',
    testerPassword: process.env.DEEPSEEK_P0_TESTER_PASSWORD ?? 'Tester123456!',
  })
  console.log(JSON.stringify(report))
}
