import { execFile, spawn } from 'node:child_process'
import { once } from 'node:events'
import net from 'node:net'
import process from 'node:process'
import { promisify } from 'node:util'

const execFileAsync = promisify(execFile)
const root = new URL('..', import.meta.url).pathname.replace(/\/$/, '')
const reuseServer = process.env.INTAVERN_E2E_REUSE_SERVER === 'true'
const adminPassword = process.env.INTAVERN_E2E_ADMIN_PASSWORD ?? 'Admin123456!'
const children = []
let postgresContainer = null
let cleaning = false

function log(message) {
  process.stdout.write(`[player-e2e] ${message}\n`)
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
  if (postgresContainer) {
    await execFileAsync('docker', ['rm', '-f', postgresContainer]).catch(() => undefined)
  }
}

async function freePort() {
  const server = net.createServer()
  server.unref()
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0
  await new Promise(resolve => server.close(resolve))
  if (!port) throw new Error('Could not allocate a local port')
  return port
}

async function waitForUrl(url, label, timeoutMs = 90_000) {
  const deadline = Date.now() + timeoutMs
  let lastError = null
  while (Date.now() < deadline) {
    try {
      const response = await fetch(url)
      if (response.ok) return
      lastError = new Error(`${label} returned HTTP ${response.status}`)
    } catch (error) {
      lastError = error
    }
    await new Promise(resolve => setTimeout(resolve, 500))
  }
  throw new Error(`${label} did not become ready: ${lastError?.message ?? 'timeout'}`)
}

async function activateM1Fixture(apiUrl) {
  const login = await fetch(`${apiUrl}/api/v1/auth/login`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email: 'admin@example.com', password: adminPassword }),
  })
  const loginBody = await login.json()
  if (!login.ok || !loginBody.data?.accessToken) {
    throw new Error(`E2E admin login failed: ${JSON.stringify(loginBody)}`)
  }
  const fixture = await fetch(`${apiUrl}/api/v1/admin/test-console/fixtures/M1_ACTIVE`, {
    method: 'POST',
    headers: {
      authorization: `Bearer ${loginBody.data.accessToken}`,
      'content-type': 'application/json',
    },
  })
  const fixtureBody = await fixture.json()
  if (!fixture.ok) throw new Error(`M1_ACTIVE fixture failed: ${JSON.stringify(fixtureBody)}`)
  log(`M1_ACTIVE fixture applied: ${JSON.stringify(fixtureBody.data)}`)
}

async function startIsolatedStack() {
  const apiPort = await freePort()
  const webPort = await freePort()
  postgresContainer = `intavern-player-e2e-${process.pid}-${Date.now()}`
  log(`starting isolated PostgreSQL container ${postgresContainer}`)
  await execFileAsync('docker', [
    'run', '--rm', '--detach', '--name', postgresContainer,
    '-e', 'POSTGRES_DB=intavern',
    '-e', 'POSTGRES_USER=intavern',
    '-e', 'POSTGRES_PASSWORD=intavern_e2e',
    '-p', '127.0.0.1::5432',
    'postgres:16-alpine',
  ])
  const { stdout } = await execFileAsync('docker', ['port', postgresContainer, '5432/tcp'])
  const databasePort = Number(stdout.trim().split(':').at(-1))
  if (!databasePort) throw new Error(`Could not resolve PostgreSQL port from: ${stdout}`)

  const deadline = Date.now() + 60_000
  while (Date.now() < deadline) {
    const ready = await execFileAsync(
      'docker', ['exec', postgresContainer, 'pg_isready', '-U', 'intavern', '-d', 'intavern'],
    ).then(() => true, () => false)
    if (ready) break
    await new Promise(resolve => setTimeout(resolve, 500))
  }

  const apiUrl = `http://127.0.0.1:${apiPort}`
  const webUrl = `http://127.0.0.1:${webPort}`
  log(`starting Java API on ${apiUrl}`)
  start('mvn', ['-f', 'apps/server-java/pom.xml', 'spring-boot:run'], {
    SERVER_PORT: String(apiPort),
    SPRING_PROFILES_ACTIVE: 'local',
    SPRING_DATASOURCE_URL: `jdbc:postgresql://127.0.0.1:${databasePort}/intavern`,
    SPRING_DATASOURCE_USERNAME: 'intavern',
    SPRING_DATASOURCE_PASSWORD: 'intavern_e2e',
    FRONTEND_URL: webUrl,
    ADMIN_URL: 'http://127.0.0.1:5174',
    INTAVERN_TEST_CONSOLE_ENABLED: 'true',
    INTAVERN_LOCAL_FIXTURES_ENABLED: 'true',
    INTAVERN_EMAIL_VERIFICATION_BYPASS: 'true',
    INTAVERN_FIXTURE_ADMIN_PASSWORD: adminPassword,
    INTAVERN_FIXTURE_TESTER_PASSWORD: 'Tester123456!',
    INTAVERN_FIXTURE_PLAYER_PASSWORD: 'User123456!',
    INTAVERN_GENERATION_JOB_READY_DELAY_MS: '0',
    INTAVERN_GENERATION_JOB_LEASE_MS: '300000',
  })
  await waitForUrl(`${apiUrl}/actuator/health`, 'Java API')
  await activateM1Fixture(apiUrl)

  log(`starting Player Web on ${webUrl}`)
  start('npm', [
    'run', 'dev', '--prefix', 'apps/web', '--',
    '--host', '127.0.0.1', '--port', String(webPort), '--strictPort',
  ], { VITE_API_PROXY_TARGET: apiUrl })
  await waitForUrl(webUrl, 'Player Web')
  return { apiUrl, webUrl }
}

async function main() {
  const urls = reuseServer
    ? {
        apiUrl: process.env.INTAVERN_E2E_API_URL ?? 'http://127.0.0.1:3000',
        webUrl: process.env.INTAVERN_E2E_BASE_URL ?? 'http://127.0.0.1:5173',
      }
    : await startIsolatedStack()
  if (reuseServer) {
    await waitForUrl(`${urls.apiUrl}/actuator/health`, 'reused Java API', 15_000)
    await waitForUrl(urls.webUrl, 'reused Player Web', 15_000)
    if (process.env.INTAVERN_E2E_APPLY_M1_FIXTURE === 'true') await activateM1Fixture(urls.apiUrl)
  }
  log(`running Playwright against ${urls.webUrl}`)
  const playwrightArgs = ['test', '--config', 'playwright.config.ts']
  if (process.env.INTAVERN_E2E_PROJECT) {
    playwrightArgs.push('--project', process.env.INTAVERN_E2E_PROJECT)
  }
  const playwright = start(
    'node_modules/.bin/playwright', playwrightArgs,
    {
      INTAVERN_E2E_API_URL: urls.apiUrl,
      INTAVERN_E2E_BASE_URL: urls.webUrl,
      INTAVERN_E2E_ADMIN_PASSWORD: adminPassword,
    },
  )
  const [code, signal] = await once(playwright, 'exit')
  if (code !== 0) throw new Error(`Playwright failed with ${signal ?? `exit code ${code}`}`)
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
