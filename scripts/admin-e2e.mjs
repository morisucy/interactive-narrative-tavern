import { spawn } from 'node:child_process'
import { once } from 'node:events'
import net from 'node:net'
import process from 'node:process'

const root = new URL('..', import.meta.url).pathname.replace(/\/$/, '')
let admin = null

async function freePort() {
  const server = net.createServer()
  server.unref()
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0
  await new Promise(resolve => server.close(resolve))
  if (!port) throw new Error('Could not allocate Admin E2E port')
  return port
}

async function waitForUrl(url) {
  const deadline = Date.now() + 30_000
  while (Date.now() < deadline) {
    try {
      const response = await fetch(url)
      if (response.ok) return
    } catch {
      // The development server is still starting.
    }
    await new Promise(resolve => setTimeout(resolve, 250))
  }
  throw new Error(`Admin Web did not become ready: ${url}`)
}

async function stop() {
  if (!admin || admin.exitCode !== null) return
  try {
    process.kill(-admin.pid, 'SIGTERM')
  } catch {
    return
  }
  await Promise.race([once(admin, 'exit'), new Promise(resolve => setTimeout(resolve, 5_000))])
}

const port = await freePort()
const baseURL = `http://127.0.0.1:${port}/admin/`

try {
  admin = spawn('npm', [
    'run', 'dev', '--prefix', 'apps/admin', '--',
    '--host', '127.0.0.1', '--port', String(port), '--strictPort',
  ], { cwd: root, detached: true, stdio: 'inherit' })
  await waitForUrl(baseURL)
  const playwright = spawn(
    'node_modules/.bin/playwright', ['test', '--config', 'playwright.admin.config.ts'],
    { cwd: root, stdio: 'inherit', env: { ...process.env, INTAVERN_ADMIN_E2E_BASE_URL: baseURL } },
  )
  const [code] = await once(playwright, 'exit')
  if (code !== 0) throw new Error(`Admin Playwright failed with exit code ${code}`)
} finally {
  await stop()
}
