import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import {
  chmodSync,
  copyFileSync,
  mkdirSync,
  mkdtempSync,
  readFileSync,
  rmSync,
  writeFileSync,
} from 'node:fs'
import net from 'node:net'
import { tmpdir } from 'node:os'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'
import test from 'node:test'

const root = dirname(dirname(fileURLToPath(import.meta.url)))

function writeExecutable(path, contents) {
  writeFileSync(path, contents)
  chmodSync(path, 0o755)
}

test('Mailpit publishes SMTP and UI only on IPv4 loopback', () => {
  const compose = readFileSync(join(root, 'infra', 'docker-compose.yml'), 'utf8')
  assert.match(compose, /^\s+- "127\.0\.0\.1:1025:1025"$/m)
  assert.match(compose, /^\s+- "127\.0\.0\.1:8025:8025"$/m)
  assert.doesNotMatch(compose, /^\s+- "(?:0\.0\.0\.0:)?(?:1025:1025|8025:8025)"$/m)
})

test('current Java runtime entrypoints agree on API port 3100', () => {
  const exampleConfig = readFileSync(join(root, 'config', 'local-stack.env.example'), 'utf8')
  const applicationConfig = readFileSync(join(root, 'apps', 'server-java', 'src', 'main', 'resources', 'application.yml'), 'utf8')
  const javaDockerfile = readFileSync(join(root, 'apps', 'server-java', 'Dockerfile'), 'utf8')
  const productionCompose = readFileSync(join(root, 'docker-compose.prod.yml'), 'utf8')
  const playerVite = readFileSync(join(root, 'apps', 'web', 'vite.config.ts'), 'utf8')
  const adminVite = readFileSync(join(root, 'apps', 'admin', 'vite.config.ts'), 'utf8')
  const playerNginx = readFileSync(join(root, 'infra', 'nginx.conf'), 'utf8')
  const adminNginx = readFileSync(join(root, 'infra', 'nginx-admin.conf'), 'utf8')
  const renderStackConfig = readFileSync(join(root, 'scripts', 'render-stack-config.sh'), 'utf8')
  const stackDeploy = readFileSync(join(root, 'scripts', 'stack-deploy.sh'), 'utf8')

  assert.match(exampleConfig, /^API_HOST=127\.0\.0\.1$/m)
  assert.match(exampleConfig, /^API_PORT=3100$/m)
  assert.match(exampleConfig, /^API_BASE_URL=http:\/\/127\.0\.0\.1:3100$/m)
  assert.match(applicationConfig, /\$\{SERVER_ADDRESS:127\.0\.0\.1\}/)
  assert.match(applicationConfig, /\$\{SERVER_PORT:3100\}/)
  assert.match(javaDockerfile, /^EXPOSE 3100$/m)
  assert.match(productionCompose, /^\s+SERVER_ADDRESS: "0\.0\.0\.0"$/m)
  assert.match(productionCompose, /^\s+SERVER_PORT: "3100"$/m)
  assert.match(playerVite, /http:\/\/127\.0\.0\.1:3100/)
  assert.match(adminVite, /http:\/\/127\.0\.0\.1:3100/)
  assert.match(playerNginx, /proxy_pass http:\/\/api:3100;/)
  assert.match(adminNginx, /proxy_pass http:\/\/api:3100;/)
  assert.match(renderStackConfig, /^SERVER_ADDRESS=\$API_HOST$/m)
  assert.match(renderStackConfig, /^SERVER_PORT=\$API_PORT$/m)
  assert.equal(
    stackDeploy.match(/export VITE_API_PROXY_TARGET=\\"\$API_BASE_URL\\"/g)?.length,
    2,
    'Player and Admin must both receive the configured API proxy target',
  )
})

test('production API requires encrypted mail payload key configuration', () => {
  const productionCompose = readFileSync(join(root, 'docker-compose.prod.yml'), 'utf8')
  const apiService = productionCompose.match(/^  api:\n[\s\S]*?(?=^  web:)/m)?.[0]

  assert.ok(apiService, 'production Compose must define the API service')
  assert.match(
    apiService,
    /^\s{6}INTAVERN_MAIL_PAYLOAD_ACTIVE_KEY_ID: \$\{INTAVERN_MAIL_PAYLOAD_ACTIVE_KEY_ID:\?INTAVERN_MAIL_PAYLOAD_ACTIVE_KEY_ID is required\}$/m,
  )
  assert.match(
    apiService,
    /^\s{6}INTAVERN_MAIL_PAYLOAD_ENCRYPTION_KEYS: \$\{INTAVERN_MAIL_PAYLOAD_ENCRYPTION_KEYS:\?INTAVERN_MAIL_PAYLOAD_ENCRYPTION_KEYS is required\}$/m,
  )
})

test('production API passes through runtime role and mail job runner settings', () => {
  const productionCompose = readFileSync(join(root, 'docker-compose.prod.yml'), 'utf8')
  const apiService = productionCompose.match(/^  api:\n[\s\S]*?(?=^  web:)/m)?.[0]

  assert.ok(apiService, 'production Compose must define the API service')
  const passthroughDefaults = {
    INTAVERN_RUNTIME_ROLE: 'COMBINED',
    INTAVERN_MAIL_JOB_RUNNER_ENABLED: 'true',
    INTAVERN_MAIL_JOB_MAX_ATTEMPTS: '3',
    INTAVERN_MAIL_JOB_LEASE_MS: '30000',
    INTAVERN_MAIL_JOB_LEASE_RENEW_MS: '5000',
    INTAVERN_MAIL_JOB_BASE_RETRY_DELAY_MS: '1000',
    INTAVERN_MAIL_JOB_MAX_RETRY_DELAY_MS: '30000',
    INTAVERN_MAIL_JOB_POLL_INTERVAL_MS: '1000',
    INTAVERN_MAIL_JOB_SHUTDOWN_GRACE_MS: '10000',
  }
  for (const [variable, fallback] of Object.entries(passthroughDefaults)) {
    assert.match(
      apiService,
      new RegExp(`^\\s{6}${variable}: \\$\\{${variable}:-${fallback}\\}$`, 'm'),
      `${variable} must be deploy-time configurable with the application default ${fallback}`,
    )
  }
})

async function run(command, args, { timeoutMs = 0, ...options }) {
  const child = spawn(command, args, options)
  let stdout = ''
  let stderr = ''
  let timedOut = false
  child.stdout.on('data', chunk => { stdout += chunk })
  child.stderr.on('data', chunk => { stderr += chunk })
  const timeout = timeoutMs > 0
    ? setTimeout(() => {
        timedOut = true
        child.kill('SIGKILL')
      }, timeoutMs)
    : null
  const [status] = await once(child, 'close')
  if (timeout) clearTimeout(timeout)
  return { status, stdout, stderr, timedOut }
}

test('stack deploy does not start P0 when health is 200 but Java readiness is still 503', async () => {
  const fixtureRoot = mkdtempSync(join(tmpdir(), 'intavern-stack-deploy-'))
  const fakeBin = join(fixtureRoot, 'bin')
  const runtimeDir = join(fixtureRoot, 'runtime')
  const eventLog = join(fixtureRoot, 'events.log')
  const readinessCount = join(fixtureRoot, 'readiness-count')
  const sockets = new Set()
  const tcpServer = net.createServer(socket => {
    sockets.add(socket)
    socket.on('close', () => sockets.delete(socket))
    socket.end()
  })

  mkdirSync(fakeBin)
  mkdirSync(join(fixtureRoot, 'scripts'))
  mkdirSync(join(fixtureRoot, 'node_modules'))
  mkdirSync(join(fixtureRoot, 'apps', 'server-java', 'target'), { recursive: true })
  mkdirSync(join(fixtureRoot, 'apps', 'web'), { recursive: true })
  copyFileSync(join(root, 'scripts', 'stack-deploy.sh'), join(fixtureRoot, 'scripts', 'stack-deploy.sh'))
  writeExecutable(join(fixtureRoot, 'scripts', 'render-stack-config.sh'), '#!/usr/bin/env bash\nexit 0\n')

  for (const command of ['mvn', 'nohup']) {
    writeExecutable(join(fakeBin, command), '#!/usr/bin/env bash\nexit 0\n')
  }
  writeExecutable(join(fakeBin, 'npm'), `#!/usr/bin/env bash
echo 'unit-gate' >> "$EVENT_LOG"
`)
  writeExecutable(join(fakeBin, 'docker'), `#!/usr/bin/env bash
echo 'docker' >> "$EVENT_LOG"
echo "docker-command:$*" >> "$EVENT_LOG"
`)
  writeExecutable(join(fakeBin, 'lsof'), '#!/usr/bin/env bash\nexit 1\n')
  writeExecutable(join(fakeBin, 'kill'), `#!/usr/bin/env bash
echo "kill:$*" >> "$EVENT_LOG"
exit 0
`)
  writeExecutable(join(fakeBin, 'sleep'), '#!/usr/bin/env bash\nexit 0\n')
  writeExecutable(join(fakeBin, 'node'), `#!/usr/bin/env bash
echo 'p0-smoke' >> "$EVENT_LOG"
exit 0
`)
  writeExecutable(join(fakeBin, 'curl'), `#!/usr/bin/env bash
set -euo pipefail
url="\${!#}"
case "$url" in
  */api/health)
    echo 'health:200' >> "$EVENT_LOG"
    ;;
  */actuator/health/readiness)
    count=0
    if [[ -f "$READINESS_COUNT" ]]; then
      count="$(< "$READINESS_COUNT")"
    fi
    count=$((count + 1))
    echo "$count" > "$READINESS_COUNT"
    echo "readiness:$count" >> "$EVENT_LOG"
    if (( count < 3 )); then
      exit 22
    fi
    ;;
  *)
    echo "http:$url" >> "$EVENT_LOG"
    ;;
esac
exit 0
`)

  tcpServer.listen(0, '127.0.0.1')
  await once(tcpServer, 'listening')
  const address = tcpServer.address()
  const postgresPort = typeof address === 'object' && address ? address.port : 0
  const configFile = join(fixtureRoot, 'local-stack.env')
  writeFileSync(configFile, `
STACK_COMPOSE_FILE=${join(fixtureRoot, 'compose.yml')}
STACK_RUNTIME_DIR=${runtimeDir}
STACK_LOG_DIR=${join(runtimeDir, 'logs')}
API_RUNTIME=java
ENABLE_PGADMIN=false
ENABLE_MAILPIT=true
POSTGRES_HOST=127.0.0.1
POSTGRES_PORT=${postgresPort}
MINIO_HOST=127.0.0.1
MINIO_PORT=19000
API_PORT=13000
WEB_HOST=127.0.0.1
WEB_PORT=15173
ADMIN_PORT=15174
API_BASE_URL=http://127.0.0.1:13000
WEB_BASE_URL=http://127.0.0.1:15173
ADMIN_BASE_URL=
RUN_P0_UNIT_GATE=true
RUN_P0_SMOKE=true
`)

  try {
    const healthy = await run(join(fakeBin, 'curl'), ['-fsS', 'http://127.0.0.1:13000/api/health'], {
      env: {
        ...process.env,
        EVENT_LOG: eventLog,
        READINESS_COUNT: readinessCount,
      },
      stdio: ['ignore', 'pipe', 'pipe'],
    })
    assert.equal(healthy.status, 0, healthy.stderr)

    const result = await run('/bin/bash', [join(fixtureRoot, 'scripts', 'stack-deploy.sh'), configFile], {
      cwd: fixtureRoot,
      env: {
        ...process.env,
        PATH: `${fakeBin}:${process.env.PATH ?? '/usr/bin:/bin'}`,
        EVENT_LOG: eventLog,
        READINESS_COUNT: readinessCount,
      },
      stdio: ['ignore', 'pipe', 'pipe'],
    })
    assert.equal(result.status, 0, `${result.stdout}\n${result.stderr}`)

    const events = readFileSync(eventLog, 'utf8').trim().split('\n')
    const p0Index = events.indexOf('p0-smoke')
    assert.equal(events[0], 'health:200')
    assert.ok(events.indexOf('unit-gate') < events.indexOf('docker'), `unexpected event order: ${events.join(', ')}`)
    assert.ok(
      events.some(event => event.includes('--profile mail up -d mailpit')),
      `Mailpit profile was not started: ${events.join(', ')}`,
    )
    assert.deepEqual(events.filter(event => event.startsWith('readiness:')), [
      'readiness:1',
      'readiness:2',
      'readiness:3',
    ])
    assert.ok(p0Index > events.indexOf('readiness:3'), `unexpected event order: ${events.join(', ')}`)

    writeFileSync(
      configFile,
      readFileSync(configFile, 'utf8').replace('ENABLE_MAILPIT=true', 'ENABLE_MAILPIT=false'),
    )
    writeFileSync(eventLog, '')
    const disabledResult = await run(
      '/bin/bash',
      [join(fixtureRoot, 'scripts', 'stack-deploy.sh'), configFile],
      {
        cwd: fixtureRoot,
        env: {
          ...process.env,
          PATH: `${fakeBin}:${process.env.PATH ?? '/usr/bin:/bin'}`,
          EVENT_LOG: eventLog,
          READINESS_COUNT: readinessCount,
        },
        stdio: ['ignore', 'pipe', 'pipe'],
      },
    )
    assert.equal(disabledResult.status, 0, `${disabledResult.stdout}\n${disabledResult.stderr}`)
    const disabledEvents = readFileSync(eventLog, 'utf8').trim().split('\n')
    assert.ok(
      disabledEvents.some(event => event.includes('--profile mail stop mailpit')),
      `Mailpit profile was not stopped: ${disabledEvents.join(', ')}`,
    )
    assert.ok(
      !disabledEvents.some(event => event.includes('--profile mail up -d mailpit')),
      `Mailpit was unexpectedly restarted: ${disabledEvents.join(', ')}`,
    )
  } finally {
    tcpServer.close()
    for (const socket of sockets) socket.destroy()
    rmSync(fixtureRoot, { recursive: true, force: true })
  }
})

test('stack deploy fails within its HTTP deadline when a server accepts but never responds', async () => {
  const fixtureRoot = mkdtempSync(join(tmpdir(), 'intavern-stack-deploy-hang-'))
  const fakeBin = join(fixtureRoot, 'bin')
  const runtimeDir = join(fixtureRoot, 'runtime')
  const eventLog = join(fixtureRoot, 'events.log')
  const sockets = new Set()
  const trackSocket = socket => {
    sockets.add(socket)
    socket.on('close', () => sockets.delete(socket))
  }
  const postgresServer = net.createServer(socket => {
    trackSocket(socket)
    socket.end()
  })
  const healthyHttpServer = net.createServer(socket => {
    trackSocket(socket)
    socket.once('data', () => {
      socket.end('HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok')
    })
  })
  let hangingConnections = 0
  const hangingHttpServer = net.createServer(socket => {
    trackSocket(socket)
    hangingConnections += 1
  })

  mkdirSync(fakeBin)
  mkdirSync(join(fixtureRoot, 'scripts'))
  mkdirSync(join(fixtureRoot, 'node_modules'))
  mkdirSync(join(fixtureRoot, 'apps', 'server-java', 'target'), { recursive: true })
  mkdirSync(join(fixtureRoot, 'apps', 'web'), { recursive: true })
  copyFileSync(join(root, 'scripts', 'stack-deploy.sh'), join(fixtureRoot, 'scripts', 'stack-deploy.sh'))
  writeExecutable(join(fixtureRoot, 'scripts', 'render-stack-config.sh'), '#!/usr/bin/env bash\nexit 0\n')
  writeFileSync(eventLog, '')

  for (const command of ['docker', 'mvn', 'nohup']) {
    writeExecutable(join(fakeBin, command), '#!/usr/bin/env bash\nexit 0\n')
  }
  writeExecutable(join(fakeBin, 'lsof'), '#!/usr/bin/env bash\nexit 1\n')
  writeExecutable(join(fakeBin, 'kill'), `#!/usr/bin/env bash
echo "kill:$*" >> "$EVENT_LOG"
exit 0
`)
  writeExecutable(join(fakeBin, 'sleep'), '#!/usr/bin/env bash\nexit 0\n')
  writeExecutable(join(fakeBin, 'node'), `#!/usr/bin/env bash
echo 'p0-smoke' >> "$EVENT_LOG"
exit 0
`)

  const listen = async server => {
    server.listen(0, '127.0.0.1')
    await once(server, 'listening')
    const address = server.address()
    return typeof address === 'object' && address ? address.port : 0
  }
  const postgresPort = await listen(postgresServer)
  const healthyHttpPort = await listen(healthyHttpServer)
  const hangingHttpPort = await listen(hangingHttpServer)
  const configFile = join(fixtureRoot, 'local-stack.env')
  writeFileSync(configFile, `
STACK_COMPOSE_FILE=${join(fixtureRoot, 'compose.yml')}
STACK_RUNTIME_DIR=${runtimeDir}
STACK_LOG_DIR=${join(runtimeDir, 'logs')}
STACK_HTTP_WAIT_RETRIES=1
STACK_HTTP_RETRY_DELAY_SECONDS=0
STACK_HTTP_CONNECT_TIMEOUT_SECONDS=0.1
STACK_HTTP_MAX_TIME_SECONDS=0.2
API_RUNTIME=java
ENABLE_PGADMIN=false
POSTGRES_HOST=127.0.0.1
POSTGRES_PORT=${postgresPort}
MINIO_HOST=127.0.0.1
MINIO_PORT=${healthyHttpPort}
API_PORT=${hangingHttpPort}
WEB_HOST=127.0.0.1
WEB_PORT=${healthyHttpPort}
ADMIN_PORT=15174
API_BASE_URL=http://127.0.0.1:${hangingHttpPort}
WEB_BASE_URL=http://127.0.0.1:${healthyHttpPort}
ADMIN_BASE_URL=
RUN_P0_UNIT_GATE=false
RUN_P0_SMOKE=true
`)

  const startedAt = Date.now()
  try {
    const result = await run('/bin/bash', [join(fixtureRoot, 'scripts', 'stack-deploy.sh'), configFile], {
      cwd: fixtureRoot,
      env: {
        ...process.env,
        PATH: `${fakeBin}:${process.env.PATH ?? '/usr/bin:/bin'}`,
        EVENT_LOG: eventLog,
      },
      stdio: ['ignore', 'pipe', 'pipe'],
      timeoutMs: 1_500,
    })

    assert.equal(result.timedOut, false, 'stack deploy exceeded the configured HTTP deadline')
    assert.notEqual(result.status, 0, 'an unresponsive readiness endpoint must fail deployment')
    assert.match(result.stderr, /Timed out waiting for .*\/actuator\/health\/readiness/)
    assert.ok(Date.now() - startedAt < 1_500, 'bounded failure exceeded the test deadline')
    assert.ok(hangingConnections > 0, 'the readiness server never accepted a connection')
    assert.doesNotMatch(readFileSync(eventLog, 'utf8'), /p0-smoke/)
  } finally {
    postgresServer.close()
    healthyHttpServer.close()
    hangingHttpServer.close()
    for (const socket of sockets) socket.destroy()
    rmSync(fixtureRoot, { recursive: true, force: true })
  }
})

test('stack app stop only targets listening processes on application ports', async () => {
  const fixtureRoot = mkdtempSync(join(tmpdir(), 'intavern-stack-stop-apps-'))
  const fakeBin = join(fixtureRoot, 'bin')
  const eventLog = join(fixtureRoot, 'events.log')
  mkdirSync(fakeBin)
  mkdirSync(join(fixtureRoot, 'scripts'))
  copyFileSync(join(root, 'scripts', 'stack-stop-apps.sh'), join(fixtureRoot, 'scripts', 'stack-stop-apps.sh'))
  writeExecutable(join(fakeBin, 'lsof'), `#!/usr/bin/env bash
echo "lsof:$*" >> "$EVENT_LOG"
echo 4242
`)
  writeExecutable(join(fakeBin, 'kill'), `#!/usr/bin/env bash
echo "kill:$*" >> "$EVENT_LOG"
`)

  try {
    const result = await run('/bin/bash', [join(fixtureRoot, 'scripts', 'stack-stop-apps.sh')], {
      cwd: fixtureRoot,
      env: {
        ...process.env,
        PATH: `${fakeBin}:${process.env.PATH ?? '/usr/bin:/bin'}`,
        EVENT_LOG: eventLog,
      },
      stdio: ['ignore', 'pipe', 'pipe'],
    })
    assert.equal(result.status, 0, `${result.stdout}\n${result.stderr}`)
    assert.deepEqual(
      readFileSync(eventLog, 'utf8').trim().split('\n').filter(line => line.startsWith('lsof:')),
      [
        'lsof:-tiTCP:3100 -sTCP:LISTEN',
        'lsof:-tiTCP:5173 -sTCP:LISTEN',
        'lsof:-tiTCP:5174 -sTCP:LISTEN',
      ],
    )
  } finally {
    rmSync(fixtureRoot, { recursive: true, force: true })
  }
})

test('infra startup renders local service env before invoking Compose', async () => {
  const fixtureRoot = mkdtempSync(join(tmpdir(), 'intavern-dev-up-'))
  const fakeBin = join(fixtureRoot, 'bin')
  const eventLog = join(fixtureRoot, 'events.log')
  const configFile = join(fixtureRoot, 'custom-stack.env')
  mkdirSync(fakeBin)
  mkdirSync(join(fixtureRoot, 'scripts'))
  mkdirSync(join(fixtureRoot, 'infra'))
  copyFileSync(join(root, 'scripts', 'dev-up.sh'), join(fixtureRoot, 'scripts', 'dev-up.sh'))
  writeFileSync(join(fixtureRoot, 'infra', 'docker-compose.yml'), 'services: {}\n')
  writeFileSync(configFile, 'STACK_NAME=test\nENABLE_MAILPIT=true\n')
  writeExecutable(join(fixtureRoot, 'scripts', 'render-stack-config.sh'), `#!/usr/bin/env bash
echo "render:$*" >> "$EVENT_LOG"
`)
  writeExecutable(join(fakeBin, 'docker'), `#!/usr/bin/env bash
echo "docker:$*" >> "$EVENT_LOG"
`)

  try {
    const result = await run('/bin/bash', [join(fixtureRoot, 'scripts', 'dev-up.sh'), '--profile', 'tools'], {
      cwd: fixtureRoot,
      env: {
        ...process.env,
        PATH: `${fakeBin}:${process.env.PATH ?? '/usr/bin:/bin'}`,
        EVENT_LOG: eventLog,
        LOCAL_STACK_CONFIG: configFile,
      },
      stdio: ['ignore', 'pipe', 'pipe'],
    })
    assert.equal(result.status, 0, `${result.stdout}\n${result.stderr}`)
    assert.deepEqual(readFileSync(eventLog, 'utf8').trim().split('\n'), [
      `render:${configFile}`,
      `docker:compose -f ${join(fixtureRoot, 'infra', 'docker-compose.yml')} --profile tools --profile mail up -d --wait`,
    ])

    writeFileSync(configFile, 'STACK_NAME=test\nENABLE_MAILPIT=false\n')
    writeFileSync(eventLog, '')
    const disabledResult = await run('/bin/bash', [
      join(fixtureRoot, 'scripts', 'dev-up.sh'),
      '--profile',
      'tools',
    ], {
      env: {
        ...process.env,
        PATH: `${fakeBin}:${process.env.PATH}`,
        LOCAL_STACK_CONFIG: configFile,
        EVENT_LOG: eventLog,
      },
      stdio: ['ignore', 'pipe', 'pipe'],
    })
    assert.equal(disabledResult.status, 0, `${disabledResult.stdout}\n${disabledResult.stderr}`)
    assert.deepEqual(readFileSync(eventLog, 'utf8').trim().split('\n'), [
      `render:${configFile}`,
      `docker:compose -f ${join(fixtureRoot, 'infra', 'docker-compose.yml')} --profile mail stop mailpit`,
      `docker:compose -f ${join(fixtureRoot, 'infra', 'docker-compose.yml')} --profile tools up -d --wait`,
    ])
  } finally {
    rmSync(fixtureRoot, { recursive: true, force: true })
  }
})

test('stack config preserves mail, payload-key, runner, and runtime-role values', async () => {
  const fixtureRoot = mkdtempSync(join(tmpdir(), 'intavern-render-mail-'))
  const configFile = join(fixtureRoot, 'local-stack.env')
  const runtimeDir = join(fixtureRoot, 'runtime')
  const serverEnv = join(fixtureRoot, 'apps', 'server-java', '.env')
  mkdirSync(join(fixtureRoot, 'scripts'))
  mkdirSync(join(fixtureRoot, 'apps', 'server-java'), { recursive: true })
  copyFileSync(
    join(root, 'scripts', 'render-stack-config.sh'),
    join(fixtureRoot, 'scripts', 'render-stack-config.sh'),
  )
  writeFileSync(configFile, `${readFileSync(join(root, 'config', 'local-stack.env.example'), 'utf8')}
STACK_PROJECT_ROOT=${fixtureRoot}
STACK_RUNTIME_DIR=${runtimeDir}
INTAVERN_MAIL_FROM_NAME='Tavern QA Team'
INTAVERN_MAIL_SMTP_PASSWORD='smtp pass$word;[]'
INTAVERN_MAIL_PAYLOAD_ACTIVE_KEY_ID=qa-v2
INTAVERN_MAIL_PAYLOAD_ENCRYPTION_KEYS='qa-v2:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=,qa-v1:YWJjZGVmMDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODk='
INTAVERN_MAIL_JOB_RUNNER_ENABLED=false
INTAVERN_MAIL_JOB_MAX_ATTEMPTS=7
INTAVERN_MAIL_JOB_LEASE_MS=45000
INTAVERN_MAIL_JOB_LEASE_RENEW_MS=9000
INTAVERN_MAIL_JOB_BASE_RETRY_DELAY_MS=1500
INTAVERN_MAIL_JOB_MAX_RETRY_DELAY_MS=45000
INTAVERN_MAIL_JOB_POLL_INTERVAL_MS=2500
INTAVERN_MAIL_JOB_SHUTDOWN_GRACE_MS=12000
INTAVERN_RUNTIME_ROLE=WORKER
`)

  try {
    const rendered = await run('/bin/bash', [
      join(fixtureRoot, 'scripts', 'render-stack-config.sh'),
      configFile,
    ], { stdio: ['ignore', 'pipe', 'pipe'] })
    assert.equal(rendered.status, 0, `${rendered.stdout}\n${rendered.stderr}`)

    const sourced = await run('/bin/bash', [
      '-c',
      'source "$1"; printf "%s\\n" "$INTAVERN_MAIL_FROM_NAME" "$INTAVERN_MAIL_SMTP_PASSWORD" "$INTAVERN_MAIL_PAYLOAD_ACTIVE_KEY_ID" "$INTAVERN_MAIL_PAYLOAD_ENCRYPTION_KEYS" "$INTAVERN_MAIL_JOB_RUNNER_ENABLED" "$INTAVERN_MAIL_JOB_MAX_ATTEMPTS" "$INTAVERN_MAIL_JOB_LEASE_MS" "$INTAVERN_MAIL_JOB_LEASE_RENEW_MS" "$INTAVERN_MAIL_JOB_BASE_RETRY_DELAY_MS" "$INTAVERN_MAIL_JOB_MAX_RETRY_DELAY_MS" "$INTAVERN_MAIL_JOB_POLL_INTERVAL_MS" "$INTAVERN_MAIL_JOB_SHUTDOWN_GRACE_MS" "$INTAVERN_RUNTIME_ROLE"',
      'bash',
      serverEnv,
    ], { stdio: ['ignore', 'pipe', 'pipe'] })
    assert.equal(sourced.status, 0, sourced.stderr)
    assert.deepEqual(sourced.stdout.trim().split('\n'), [
      'Tavern QA Team',
      'smtp pass$word;[]',
      'qa-v2',
      'qa-v2:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=,qa-v1:YWJjZGVmMDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODk=',
      'false',
      '7',
      '45000',
      '9000',
      '1500',
      '45000',
      '2500',
      '12000',
      'WORKER',
    ])
    assert.match(
      readFileSync(join(runtimeDir, 'stack.meta.env'), 'utf8'),
      /^ENABLE_MAILPIT=false$/m,
    )
  } finally {
    rmSync(fixtureRoot, { recursive: true, force: true })
  }
})
