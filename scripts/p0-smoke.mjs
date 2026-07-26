import process from 'node:process'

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
    throw new Error('P0 smoke API URL must be an HTTP loopback origin')
  }
  return url.origin
}

const baseUrl = requireLoopbackApiUrl(process.env.API_BASE_URL ?? 'http://127.0.0.1:3100')
const requestTimeoutMs = Number(process.env.P0_SMOKE_REQUEST_TIMEOUT_MS ?? 5_000)
if (!Number.isFinite(requestTimeoutMs) || requestTimeoutMs < 1) {
  throw new Error('P0_SMOKE_REQUEST_TIMEOUT_MS must be a positive number')
}
const expectedWorldCodes = (process.env.P0_EXPECTED_WORLD_CODES ?? [
  'EMBERFALL',
  'NEON_ABYSS',
  'ASHEN_WASTES',
  'ORBITAL_FRONTIER',
  'LAST_HAVEN',
  'VEILED_CITY',
  'BRASS_SKIES',
  'DROWNED_BELL',
  'RED_DUST_FRONTIER',
  'RAIN_NOIR',
].join(','))
  .split(',')
  .map((code) => code.trim())
  .filter(Boolean)

const adminEmail = process.env.P0_ADMIN_EMAIL ?? 'admin@example.com'
const adminPassword = process.env.P0_ADMIN_PASSWORD ?? 'Admin123456!'
const playerEmail = process.env.P0_PLAYER_EMAIL ?? 'user@example.com'
const playerPassword = process.env.P0_PLAYER_PASSWORD ?? 'User123456!'

async function request(path, init = {}) {
  const response = await fetch(`${baseUrl}${path}`, {
    ...init,
    redirect: 'error',
    headers: { accept: 'application/json', ...(init.headers ?? {}) },
    signal: AbortSignal.timeout(requestTimeoutMs),
  })
  let body = null
  try {
    body = await response.json()
  } catch {
    // The status code below still identifies the failure for non-JSON responses.
  }
  if (!response.ok) {
    throw new Error(`${init.method ?? 'GET'} ${path} returned ${response.status}: ${JSON.stringify(body)}`)
  }
  return body
}

async function login(email, password) {
  const body = await request('/api/v1/auth/login', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email, password }),
  })
  const token = body?.data?.accessToken
  if (!token) throw new Error(`Login succeeded without an access token for ${email}`)
  return token
}

async function logout(accessToken) {
  await request('/api/v1/auth/logout', {
    method: 'POST',
    headers: { authorization: `Bearer ${accessToken}` },
  })
}

async function main() {
  const sessionTokens = []
  const cleanupFailures = []
  let primaryFailure = null
  let report = null
  try {
    const health = await request('/api/health')
    const healthPayload = health?.data ?? health
    if (healthPayload?.service !== 'interactive-narrative-tavern-java-api') {
      throw new Error(`P0 smoke target is not the Java API: service=${healthPayload?.service ?? 'missing'}`)
    }
    const adminToken = await login(adminEmail, adminPassword)
    sessionTokens.push(adminToken)
    const playerToken = await login(playerEmail, playerPassword)
    sessionTokens.push(playerToken)
    const playerHeaders = { authorization: `Bearer ${playerToken}` }
    const adminHeaders = { authorization: `Bearer ${adminToken}` }
    const optionsBody = await request('/api/v1/adventures/options', { headers: playerHeaders })
    const options = optionsBody?.data ?? []
    const actualWorldCodes = options.map((option) => option.worldCode).sort()
    const missingWorldCodes = expectedWorldCodes.filter((code) => !actualWorldCodes.includes(code))
    const duplicateWorldCodes = actualWorldCodes.filter((code, index) => actualWorldCodes.indexOf(code) !== index)
    if (missingWorldCodes.length || duplicateWorldCodes.length) {
      throw new Error(`Playable World catalog mismatch: missing=${missingWorldCodes.join(',')} duplicate=${duplicateWorldCodes.join(',')} actual=${actualWorldCodes.join(',')}`)
    }
    if (options.some((option) => !option.modelProfiles?.length)) {
      throw new Error('Playable World catalog contains a World without an eligible model profile')
    }

    await request('/api/v1/admin/accounts?page=1&limit=1', { headers: adminHeaders })
    await request('/api/v1/admin/adventures?page=1&limit=1', { headers: adminHeaders })
    await request('/api/v1/admin/access/catalog', { headers: adminHeaders })

    report = {
      api: baseUrl,
      health: healthPayload,
      adminLogin: 'ok',
      playerLogin: 'ok',
      playableWorldCount: options.length,
      playableWorldCodes: actualWorldCodes,
      adminCoreQueries: 'ok',
      sessions: 'revoked-after-smoke',
    }
  } catch (error) {
    primaryFailure = error
  } finally {
    const cleanup = await Promise.allSettled(sessionTokens.map(logout))
    cleanupFailures.push(...cleanup
      .filter(result => result.status === 'rejected')
      .map(result => result.reason))
  }
  if (primaryFailure !== null) {
    if (cleanupFailures.length > 0) {
      throw new Error(
        `P0 smoke failed: ${errorMessage(primaryFailure)}; session cleanup also failed: ${cleanupFailures
          .map(errorMessage).join('; ')}`,
      )
    }
    throw primaryFailure
  }
  if (cleanupFailures.length > 0) {
    throw new Error(`P0 smoke could not revoke ${cleanupFailures.length} Authentication Session(s): ${cleanupFailures
      .map(errorMessage).join('; ')}`)
  }
  console.log(JSON.stringify(report))
}

function errorMessage(error) {
  return error instanceof Error && error.message ? error.message : 'unknown error'
}

await main()
