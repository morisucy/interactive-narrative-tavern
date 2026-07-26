import { spawn } from 'node:child_process'
import { once } from 'node:events'
import net from 'node:net'
import process from 'node:process'

const root = new URL('..', import.meta.url).pathname.replace(/\/$/, '')
const configuredApiUrl = process.env.INTAVERN_ADMIN_REAL_E2E_API_URL ?? 'http://127.0.0.1:3100'
const reuseAdminServer = process.env.INTAVERN_ADMIN_REAL_E2E_REUSE_SERVER === 'true'
const configuredAdminBaseUrl = process.env.INTAVERN_ADMIN_REAL_E2E_BASE_URL ?? 'http://localhost:5174/admin/'
const readinessTimeoutMs = Number(process.env.INTAVERN_ADMIN_REAL_E2E_READY_TIMEOUT_MS ?? 30_000)
const children = []
let cleaning = false

function log(message) {
  process.stdout.write(`[admin-real-e2e] ${message}\n`)
}

function start(command, args, env = {}) {
  const child = spawn(command, args, {
    cwd: root,
    env: { ...process.env, ...env },
    detached: process.platform !== 'win32',
    stdio: 'inherit',
  })
  children.push(child)
  return child
}

async function stopChild(child) {
  if (child.exitCode !== null || child.signalCode !== null) return
  try {
    if (process.platform === 'win32') child.kill('SIGTERM')
    else process.kill(-child.pid, 'SIGTERM')
  } catch {
    return
  }
  await Promise.race([once(child, 'exit'), new Promise(resolve => setTimeout(resolve, 5_000))])
  if (child.exitCode === null && child.signalCode === null) {
    try {
      if (process.platform === 'win32') child.kill('SIGKILL')
      else process.kill(-child.pid, 'SIGKILL')
    } catch {
      // The process may have exited between the state check and the signal.
    }
  }
}

async function cleanup() {
  if (cleaning) return
  cleaning = true
  for (const child of children.reverse()) await stopChild(child)
}

function requireLoopbackAdminBaseUrl(value) {
  const url = new URL(value)
  const hostname = url.hostname.replace(/^\[|\]$/g, '')
  if (url.protocol !== 'http:'
    || !['localhost', '127.0.0.1', '::1'].includes(hostname)
    || url.username
    || url.password
    || url.search
    || url.hash
    || url.pathname !== '/admin/') {
    throw new Error('Admin real-E2E base URL must be an HTTP loopback URL ending in /admin/')
  }
  return url
}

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
    throw new Error('Admin real-E2E API URL must be an HTTP loopback origin')
  }
  return url.origin
}

async function requireAvailablePort(host, port) {
  const server = net.createServer()
  server.unref()
  try {
    server.listen(port, host)
    await once(server, 'listening')
  } catch (error) {
    throw new Error(`Admin real-E2E port ${host}:${port} is already in use; set INTAVERN_ADMIN_REAL_E2E_REUSE_SERVER=true to reuse it`, { cause: error })
  } finally {
    if (server.listening) await new Promise(resolve => server.close(resolve))
  }
}

async function waitForResponse(url, label, timeoutMs = readinessTimeoutMs, child = null) {
  const deadline = Date.now() + timeoutMs
  let lastError = null
  while (Date.now() < deadline) {
    if (child && (child.exitCode !== null || child.signalCode !== null)) {
      throw new Error(`${label} process exited before becoming ready`)
    }
    try {
      const requestTimeoutMs = Math.max(1, Math.min(2_000, deadline - Date.now()))
      const response = await fetch(url, { signal: AbortSignal.timeout(requestTimeoutMs) })
      if (response.ok) return response
      lastError = new Error(`HTTP ${response.status}`)
    } catch (error) {
      lastError = error
    }
    await new Promise(resolve => setTimeout(resolve, 250))
  }
  throw new Error(`${label} did not become ready: ${lastError?.message ?? 'timeout'}`)
}

async function requireJavaHealth(url, label) {
  const response = await waitForResponse(url, label)
  const body = await response.json()
  const health = body?.data ?? body
  if (health?.service !== 'interactive-narrative-tavern-java-api') {
    throw new Error(`${label} is not the Java API: service=${health?.service ?? 'missing'}`)
  }
}

async function main() {
  if (!Number.isFinite(readinessTimeoutMs) || readinessTimeoutMs < 1) {
    throw new Error('INTAVERN_ADMIN_REAL_E2E_READY_TIMEOUT_MS must be a positive number')
  }
  const apiUrl = requireLoopbackApiUrl(configuredApiUrl)
  await requireJavaHealth(`${apiUrl}/api/health`, 'Java API')

  const adminUrl = requireLoopbackAdminBaseUrl(configuredAdminBaseUrl)
  const baseURL = adminUrl.toString()
  if (reuseAdminServer) {
    await waitForResponse(baseURL, 'reused Admin Web')
  } else {
    const port = Number(adminUrl.port || '80')
    await requireAvailablePort(adminUrl.hostname, port)
    log(`starting isolated Admin Web on trusted origin ${baseURL}`)
    const admin = start('npm', [
      'run', 'dev', '--prefix', 'apps/admin', '--',
      '--host', adminUrl.hostname, '--port', String(port), '--strictPort',
    ], { VITE_API_PROXY_TARGET: apiUrl })
    await waitForResponse(baseURL, 'Admin Web', readinessTimeoutMs, admin)
  }

  const proxyOrigin = new URL(baseURL).origin
  await requireJavaHealth(`${proxyOrigin}/api/health`, 'Admin API proxy')
  log(`running real Java smoke against ${baseURL}`)
  const playwright = start(
    'node_modules/.bin/playwright', ['test', '--config', 'playwright.admin.real.config.ts'],
    { INTAVERN_ADMIN_REAL_E2E_BASE_URL: baseURL },
  )
  const [code, signal] = await once(playwright, 'exit')
  if (code !== 0) throw new Error(`Admin real-API Playwright failed with ${signal ?? `exit code ${code}`}`)
}

for (const signal of ['SIGINT', 'SIGTERM']) {
  process.on(signal, () => {
    void cleanup().finally(() => process.exit(128 + (signal === 'SIGINT' ? 2 : 15)))
  })
}

try {
  await main()
} finally {
  await cleanup()
}
