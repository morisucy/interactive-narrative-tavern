import assert from 'node:assert/strict'
import { execFile } from 'node:child_process'
import { once } from 'node:events'
import { readFile } from 'node:fs/promises'
import net from 'node:net'
import process from 'node:process'
import test from 'node:test'
import { promisify } from 'node:util'

const execFileAsync = promisify(execFile)
const root = new URL('..', import.meta.url).pathname.replace(/\/$/, '')

test('real Admin runner rejects remote API targets before sending credentials', async () => {
  await assert.rejects(
    execFileAsync(process.execPath, ['scripts/admin-real-e2e.mjs'], {
      cwd: root,
      env: { ...process.env, INTAVERN_ADMIN_REAL_E2E_API_URL: 'https://provider.example' },
    }),
    error => /API URL must be an HTTP loopback origin/.test(error.stderr),
  )
})

test('real Admin readiness cannot hang on a socket that never responds', async () => {
  const sockets = new Set()
  const server = net.createServer(socket => {
    sockets.add(socket)
    socket.on('close', () => sockets.delete(socket))
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0
  const startedAt = Date.now()
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/admin-real-e2e.mjs'], {
        cwd: root,
        env: {
          ...process.env,
          INTAVERN_ADMIN_REAL_E2E_API_URL: `http://127.0.0.1:${port}`,
          INTAVERN_ADMIN_REAL_E2E_READY_TIMEOUT_MS: '100',
        },
      }),
      error => /Java API did not become ready/.test(error.stderr),
    )
    assert.ok(Date.now() - startedAt < 1_500, 'readiness exceeded its bounded timeout')
  } finally {
    for (const socket of sockets) socket.destroy()
    await new Promise(resolve => server.close(resolve))
  }
})

test('real Admin Playwright keeps auth traces off and installs failure capture before navigation', async () => {
  const config = await readFile(new URL('../playwright.admin.real.config.ts', import.meta.url), 'utf8')
  const spec = await readFile(new URL('../tests/e2e-admin-real/admin-real-api.spec.ts', import.meta.url), 'utf8')
  assert.match(config, /http:\/\/localhost:5174\/admin\//)
  assert.match(config, /trace: 'off'/)
  assert.ok(spec.indexOf("page.on('response'") < spec.indexOf("await page.goto('./')"))
})
