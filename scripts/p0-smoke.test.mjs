import assert from 'node:assert/strict'
import { execFile } from 'node:child_process'
import { once } from 'node:events'
import http from 'node:http'
import process from 'node:process'
import test from 'node:test'
import { promisify } from 'node:util'

const execFileAsync = promisify(execFile)
const root = new URL('..', import.meta.url).pathname.replace(/\/$/, '')

async function close(server) {
  await new Promise(resolve => server.close(resolve))
}

test('P0 smoke rejects remote API targets before sending fixture credentials', async () => {
  await assert.rejects(
    execFileAsync(process.execPath, ['scripts/p0-smoke.mjs'], {
      cwd: root,
      env: {
        ...process.env,
        API_BASE_URL: 'https://provider.example',
        P0_ADMIN_PASSWORD: 'must-not-leave-this-machine',
      },
    }),
    error => /API URL must be an HTTP loopback origin/.test(error.stderr),
  )
})

test('P0 smoke rejects an invalid request timeout before making a request', async () => {
  await assert.rejects(
    execFileAsync(process.execPath, ['scripts/p0-smoke.mjs'], {
      cwd: root,
      env: {
        ...process.env,
        API_BASE_URL: 'http://127.0.0.1:3000',
        P0_SMOKE_REQUEST_TIMEOUT_MS: '0',
      },
    }),
    error => /P0_SMOKE_REQUEST_TIMEOUT_MS must be a positive number/.test(error.stderr),
  )
})

test('P0 smoke verifies Java health before sending fixture credentials', async () => {
  const paths = []
  const server = http.createServer((request, response) => {
    paths.push(request.url)
    response.writeHead(200, { 'content-type': 'application/json' })
    response.end(JSON.stringify({ data: { service: 'not-the-java-api' } }))
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/p0-smoke.mjs'], {
        cwd: root,
        env: {
          ...process.env,
          API_BASE_URL: `http://127.0.0.1:${port}`,
          P0_ADMIN_PASSWORD: 'must-not-be-sent',
          P0_PLAYER_PASSWORD: 'must-not-be-sent',
        },
      }),
      error => /target is not the Java API/.test(error.stderr),
    )
    assert.deepEqual(paths, ['/api/health'])
  } finally {
    await close(server)
  }
})

test('P0 smoke refuses redirects before sending fixture credentials off loopback', async () => {
  const sinkRequests = []
  const sink = http.createServer((request, response) => {
    sinkRequests.push(`${request.method} ${request.url}`)
    response.writeHead(200, { 'content-type': 'application/json' })
    response.end(JSON.stringify({ data: { accessToken: 'captured-token' } }))
  })
  sink.listen(0, '127.0.0.1')
  await once(sink, 'listening')
  const sinkAddress = sink.address()
  const sinkPort = typeof sinkAddress === 'object' && sinkAddress ? sinkAddress.port : 0

  const server = http.createServer((request, response) => {
    if (request.url === '/api/health') {
      response.writeHead(200, { 'content-type': 'application/json' })
      response.end(JSON.stringify({ data: { service: 'interactive-narrative-tavern-java-api' } }))
      return
    }
    response.writeHead(307, { location: `http://127.0.0.1:${sinkPort}/captured-login` })
    response.end()
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0

  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/p0-smoke.mjs'], {
        cwd: root,
        env: {
          ...process.env,
          API_BASE_URL: `http://127.0.0.1:${port}`,
          P0_ADMIN_PASSWORD: 'must-not-leave-loopback',
          P0_PLAYER_PASSWORD: 'must-not-leave-loopback-either',
        },
      }),
      error => !error.stderr.includes('must-not-leave-loopback'),
    )
    assert.deepEqual(sinkRequests, [])
  } finally {
    await close(server)
    await close(sink)
  }
})

test('P0 smoke revokes both sessions even when a later gate fails', async () => {
  const revoked = []
  const server = http.createServer((request, response) => {
    const send = (status, body) => {
      response.writeHead(status, { 'content-type': 'application/json' })
      response.end(JSON.stringify(body))
    }
    if (request.url === '/api/health') {
      send(200, { data: { service: 'interactive-narrative-tavern-java-api' } })
    } else if (request.url === '/api/v1/auth/login') {
      let body = ''
      request.on('data', chunk => { body += chunk })
      request.on('end', () => {
        const email = JSON.parse(body).email
        send(200, { data: { accessToken: email.startsWith('admin') ? 'admin-token' : 'player-token' } })
      })
    } else if (request.url === '/api/v1/adventures/options') {
      send(200, { data: [{ worldCode: 'ONLY_WORLD', modelProfiles: [{ code: 'model' }] }] })
    } else if (request.url?.startsWith('/api/v1/admin/accounts')) {
      send(500, { code: 'EXPECTED_TEST_FAILURE' })
    } else if (request.url === '/api/v1/auth/logout') {
      revoked.push(request.headers.authorization)
      send(200, { data: { loggedOut: true } })
    } else {
      send(200, { data: {} })
    }
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0
  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/p0-smoke.mjs'], {
        cwd: root,
        env: {
          ...process.env,
          API_BASE_URL: `http://127.0.0.1:${port}`,
          P0_EXPECTED_WORLD_CODES: 'ONLY_WORLD',
        },
      }),
      error => /returned 500/.test(error.stderr),
    )
    assert.deepEqual(revoked.sort(), ['Bearer admin-token', 'Bearer player-token'])
  } finally {
    await close(server)
  }
})

test('P0 smoke reports session cleanup failures alongside the primary gate failure', async () => {
  const server = http.createServer((request, response) => {
    const send = (status, body) => {
      response.writeHead(status, { 'content-type': 'application/json' })
      response.end(JSON.stringify(body))
    }
    if (request.url === '/api/health') {
      send(200, { data: { service: 'interactive-narrative-tavern-java-api' } })
    } else if (request.url === '/api/v1/auth/login') {
      let body = ''
      request.on('data', chunk => { body += chunk })
      request.on('end', () => {
        const email = JSON.parse(body).email
        send(200, { data: { accessToken: email.startsWith('admin') ? 'admin-token' : 'player-token' } })
      })
    } else if (request.url === '/api/v1/adventures/options') {
      send(200, { data: [{ worldCode: 'ONLY_WORLD', modelProfiles: [{ code: 'model' }] }] })
    } else if (request.url === '/api/v1/auth/logout') {
      send(500, { code: 'SESSION_CLEANUP_FAILED' })
    } else {
      send(200, { data: {} })
    }
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  const address = server.address()
  const port = typeof address === 'object' && address ? address.port : 0

  try {
    await assert.rejects(
      execFileAsync(process.execPath, ['scripts/p0-smoke.mjs'], {
        cwd: root,
        env: {
          ...process.env,
          API_BASE_URL: `http://127.0.0.1:${port}`,
          P0_EXPECTED_WORLD_CODES: 'EXPECTED_WORLD',
        },
      }),
      error => /Playable World catalog mismatch/.test(error.stderr)
        && /session cleanup also failed/.test(error.stderr)
        && /returned 500/.test(error.stderr),
    )
  } finally {
    await close(server)
  }
})
