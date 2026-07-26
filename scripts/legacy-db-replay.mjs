import assert from 'node:assert/strict';
import { createHash, randomBytes, randomUUID } from 'node:crypto';
import {
  existsSync,
  readFileSync,
  readdirSync,
} from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { spawnSync } from 'node:child_process';

const SCRIPT_DIR = dirname(fileURLToPath(import.meta.url));
const ROOT_DIR = resolve(SCRIPT_DIR, '..');
const PRISMA_BASELINE = join(ROOT_DIR, 'prisma/migrations/0_init/migration.sql');
const FLYWAY_V1 = join(ROOT_DIR, 'apps/server-java/src/main/resources/db/migration/V1__init_schema.sql');
const MIGRATION_DIR = join(ROOT_DIR, 'apps/server-java/src/main/resources/db/migration');
const LEGACY_FIXTURE = join(ROOT_DIR, 'scripts/fixtures/legacy-prisma-baseline-data.sql');
const SERVER_POM = join(ROOT_DIR, 'apps/server-java/pom.xml');
const SERVER_JAR = join(ROOT_DIR, 'apps/server-java/target/interactive-narrative-tavern-server.jar');
const POSTGRES_IMAGE = 'postgres:16-alpine';
const REPLAY_LABEL = 'com.intavern.legacy-db-replay';
const DATABASE_NAME = 'intavern_legacy_replay';
const DATABASE_USER = 'intavern_replay';
const SAFE_JAVA_ENV_KEYS = Object.freeze([
  'COMSPEC',
  'HOME',
  'JAVA_HOME',
  'LANG',
  'LC_ALL',
  'LC_CTYPE',
  'LOGNAME',
  'PATH',
  'PATHEXT',
  'SYSTEMROOT',
  'TEMP',
  'TERM',
  'TMP',
  'TMPDIR',
  'USER',
]);
const LEGACY_IDS = Object.freeze({
  user: 'cmlegacyadmin000000000000001',
  profile: 'cmlegacyprofile0000000000001',
  session: 'cmlegacysession0000000000001',
  usage: 'cmlegacyusage00000000000001',
  world: 'cmlegacyworld00000000000001',
  character: 'cmlegacycharacter00000000001',
  adventure: 'cmlegacyadventure00000000001',
  turn: 'cmlegacyturn0000000000000001',
  llmLog: 'cmlegacyllmlog0000000000001',
  audit: 'cmlegacyaudit00000000000001',
});

function sha256(value) {
  return createHash('sha256').update(value).digest('hex');
}

export function assertLegacyBaselineMatches(
  prismaPath = PRISMA_BASELINE,
  flywayV1Path = FLYWAY_V1,
) {
  const prismaSql = readFileSync(prismaPath);
  const flywayV1Sql = readFileSync(flywayV1Path);
  const prismaSha256 = sha256(prismaSql);
  const flywayV1Sha256 = sha256(flywayV1Sql);
  const identical = prismaSql.equals(flywayV1Sql);

  if (!identical) {
    throw new Error(
      `Tracked Prisma baseline no longer matches Flyway V1: ${prismaSha256} != ${flywayV1Sha256}`,
    );
  }

  return { identical, prismaSha256, flywayV1Sha256 };
}

export function discoverVersionedMigrations(directory = MIGRATION_DIR) {
  const migrations = [];
  const seen = new Map();
  for (const filename of readdirSync(directory)) {
    const match = /^V(\d+)__.+\.sql$/.exec(filename);
    if (!match) continue;
    const version = BigInt(match[1]).toString();
    if (seen.has(version)) {
      throw new Error(
        `Duplicate Flyway migration version ${version}: ${seen.get(version)} and ${filename}`,
      );
    }
    seen.set(version, filename);
    migrations.push({ version, filename, path: join(directory, filename) });
  }
  migrations.sort((left, right) => {
    const leftVersion = BigInt(left.version);
    const rightVersion = BigInt(right.version);
    return leftVersion < rightVersion ? -1 : leftVersion > rightVersion ? 1 : 0;
  });
  if (migrations.length === 0 || migrations[0].version !== '1') {
    throw new Error('Flyway migration set must start at V1');
  }
  return migrations;
}

export function parseLoopbackPublishedPort(output) {
  const match = /^127\.0\.0\.1:([^\s]+)\s*$/.exec(output);
  if (!match) {
    throw new Error(`Replay PostgreSQL must be published on IPv4 loopback, got: ${output.trim() || '<empty>'}`);
  }
  const port = Number(match[1]);
  if (!Number.isInteger(port) || port < 1 || port > 65535) {
    throw new Error(`Invalid published port: ${match[1]}`);
  }
  return port;
}

export function createReplayJavaEnvironment(baseEnv, datasourceUrl, password) {
  const env = {};
  for (const key of SAFE_JAVA_ENV_KEYS) {
    if (baseEnv[key] !== undefined) env[key] = baseEnv[key];
  }
  return {
    ...env,
    SPRING_PROFILES_ACTIVE: 'local',
    SPRING_DATASOURCE_URL: datasourceUrl,
    SPRING_DATASOURCE_USERNAME: DATABASE_USER,
    SPRING_DATASOURCE_PASSWORD: password,
    INTAVERN_LOCAL_FIXTURES_ENABLED: 'false',
    INTAVERN_ADMIN_BOOTSTRAP_ENABLED: 'false',
    INTAVERN_EMAIL_VERIFICATION_BYPASS: 'false',
    INTAVERN_TEST_CONSOLE_ENABLED: 'false',
    INTAVERN_RUNTIME_ROLE: 'API',
    INTAVERN_GENERATION_JOB_SCHEDULING_ENABLED: 'false',
  };
}

function migrationFingerprint(migrations) {
  return sha256(migrations.map(({ filename, path }) => `${filename}:${sha256(readFileSync(path))}`).join('\n'));
}

function formatCommand(command, args) {
  return [command, ...args].map((part) => (/^[A-Za-z0-9_./:=@-]+$/.test(part) ? part : JSON.stringify(part))).join(' ');
}

function run(command, args, options = {}) {
  const { quiet = false, ...spawnOptions } = options;
  if (!quiet) console.log(`> ${formatCommand(command, args)}`);
  const result = spawnSync(command, args, {
    cwd: ROOT_DIR,
    encoding: 'utf8',
    maxBuffer: 64 * 1024 * 1024,
    ...spawnOptions,
  });
  if (result.error) throw result.error;
  if (result.status !== 0) {
    const stderr = typeof result.stderr === 'string' ? result.stderr.trim() : '';
    const stdout = typeof result.stdout === 'string' ? result.stdout.trim() : '';
    throw new Error(
      `${command} exited with ${result.status}${stderr ? `\n${stderr}` : ''}${stdout ? `\n${stdout}` : ''}`,
    );
  }
  return result;
}

function runStreaming(command, args, options = {}) {
  return run(command, args, { stdio: 'inherit', ...options });
}

function psql(containerId, sql, { tuplesOnly = false } = {}) {
  const args = [
    'exec', '-i', containerId,
    'psql', '--no-psqlrc', '--set', 'ON_ERROR_STOP=1', '--quiet',
    '--username', DATABASE_USER, '--dbname', DATABASE_NAME,
  ];
  if (tuplesOnly) args.push('--tuples-only', '--no-align');
  return run('docker', args, { input: sql, quiet: true }).stdout.trim();
}

function queryJson(containerId, sql) {
  const output = psql(containerId, sql, { tuplesOnly: true });
  const lines = output.split(/\r?\n/).map((line) => line.trim()).filter(Boolean);
  if (lines.length !== 1) {
    throw new Error(`Expected one JSON row from replay verification, received ${lines.length}`);
  }
  try {
    return JSON.parse(lines[0]);
  } catch (error) {
    throw new Error(`Replay verification did not return JSON: ${error.message}\n${output}`);
  }
}

function sleep(milliseconds) {
  return new Promise((resolveSleep) => setTimeout(resolveSleep, milliseconds));
}

async function waitForPostgres(containerId) {
  const deadline = Date.now() + 60_000;
  while (Date.now() < deadline) {
    const probe = spawnSync(
      'docker',
      [
        'exec', containerId,
        'psql', '--no-psqlrc', '--quiet', '--tuples-only', '--no-align',
        '--username', DATABASE_USER, '--dbname', DATABASE_NAME,
        '--command', 'SELECT 1',
      ],
      { cwd: ROOT_DIR, encoding: 'utf8' },
    );
    if (probe.status === 0 && probe.stdout.trim() === '1') return;
    await sleep(250);
  }
  const logs = run('docker', ['logs', containerId], { quiet: true }).stdout;
  throw new Error(`Throwaway PostgreSQL did not become ready within 60 seconds\n${logs}`);
}

function assertContainerOwnership(containerId, runId) {
  const label = run(
    'docker',
    ['inspect', '--format', `{{ index .Config.Labels "${REPLAY_LABEL}" }}`, containerId],
    { quiet: true },
  ).stdout.trim();
  if (label !== runId) {
    throw new Error(`Refusing to operate on container ${containerId}: replay ownership label mismatch`);
  }
}

function removeOwnedContainer(containerId, runId) {
  if (!containerId) return;
  const inspect = spawnSync(
    'docker',
    ['inspect', '--format', `{{ index .Config.Labels "${REPLAY_LABEL}" }}`, containerId],
    { cwd: ROOT_DIR, encoding: 'utf8' },
  );
  if (inspect.status !== 0) return;
  if (inspect.stdout.trim() !== runId) {
    console.error(`Refusing to remove container ${containerId}: replay ownership label mismatch`);
    return;
  }
  const removal = spawnSync('docker', ['rm', '--force', containerId], {
    cwd: ROOT_DIR,
    encoding: 'utf8',
  });
  if (removal.status !== 0) {
    console.error(`Unable to remove replay container ${containerId}: ${removal.stderr.trim()}`);
  }
}

function buildServerJar(expectedFingerprint) {
  runStreaming('mvn', ['-f', SERVER_POM, '-DskipTests', 'package']);
  if (!existsSync(SERVER_JAR)) {
    throw new Error(`Java server JAR was not created: ${SERVER_JAR}`);
  }
  const afterBuild = migrationFingerprint(discoverVersionedMigrations());
  if (afterBuild !== expectedFingerprint) {
    throw new Error('Flyway migration files changed during the replay build; rerun against a stable worktree');
  }
}

function runFlywayThroughJava(port, password) {
  const datasourceUrl = `jdbc:postgresql://127.0.0.1:${port}/${DATABASE_NAME}`;
  runStreaming(
    'java',
    [
      '-jar', SERVER_JAR,
      '--spring.main.web-application-type=none',
      '--spring.flyway.baseline-on-migrate=true',
      '--spring.flyway.baseline-version=1',
      '--intavern.cutover.migration-only=true',
      '--intavern.reference-data.import-enabled=false',
      '--intavern.runtime.role=API',
      '--intavern.generation-recovery.scheduling-enabled=false',
    ],
    {
      env: createReplayJavaEnvironment(process.env, datasourceUrl, password),
    },
  );
}

function legacyStateSql() {
  return `
    SELECT json_build_object(
      'flywayHistoryExists', to_regclass('public.flyway_schema_history') IS NOT NULL,
      'accessExpiryExists', EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'AuthSession'
          AND column_name = 'accessTokenExpiresAt'
      ),
      'userId', (SELECT "id" FROM "User" WHERE "id" = '${LEGACY_IDS.user}'),
      'sessionCount', (SELECT COUNT(*) FROM "AuthSession" WHERE "id" = '${LEGACY_IDS.session}'),
      'adventureCount', (SELECT COUNT(*) FROM "GameSession" WHERE "id" = '${LEGACY_IDS.adventure}'),
      'turnCount', (SELECT COUNT(*) FROM "GameTurn" WHERE "id" = '${LEGACY_IDS.turn}')
    );
  `;
}

function migratedStateSql() {
  return `
    SELECT json_build_object(
      'latestVersion', (
        SELECT "version" FROM "flyway_schema_history"
        WHERE "success" = TRUE ORDER BY "installed_rank" DESC LIMIT 1
      ),
      'historyRows', (SELECT COUNT(*) FROM "flyway_schema_history"),
      'failedMigrations', (SELECT COUNT(*) FROM "flyway_schema_history" WHERE "success" = FALSE),
      'baselineRows', (
        SELECT COUNT(*) FROM "flyway_schema_history"
        WHERE "type" = 'BASELINE' AND "version" = '1' AND "success" = TRUE
      ),
      'appliedVersions', (
        SELECT json_agg("version" ORDER BY "installed_rank")
        FROM "flyway_schema_history" WHERE "success" = TRUE
      ),
      'legacyRows', json_build_object(
        'users', (SELECT COUNT(*) FROM "User" WHERE "id" = '${LEGACY_IDS.user}'),
        'profiles', (SELECT COUNT(*) FROM "PlayerProfile" WHERE "id" = '${LEGACY_IDS.profile}'),
        'sessions', (SELECT COUNT(*) FROM "AuthSession" WHERE "id" = '${LEGACY_IDS.session}'),
        'usage', (SELECT COUNT(*) FROM "UserUsageDaily" WHERE "id" = '${LEGACY_IDS.usage}'),
        'worlds', (SELECT COUNT(*) FROM "WorldTemplate" WHERE "id" = '${LEGACY_IDS.world}'),
        'characters', (SELECT COUNT(*) FROM "Character" WHERE "id" = '${LEGACY_IDS.character}'),
        'adventures', (SELECT COUNT(*) FROM "GameSession" WHERE "id" = '${LEGACY_IDS.adventure}'),
        'turns', (SELECT COUNT(*) FROM "GameTurn" WHERE "id" = '${LEGACY_IDS.turn}'),
        'llmLogs', (SELECT COUNT(*) FROM "LlmRequestLog" WHERE "id" = '${LEGACY_IDS.llmLog}'),
        'auditLogs', (SELECT COUNT(*) FROM "AuditLog" WHERE "id" = '${LEGACY_IDS.audit}')
      ),
      'legacyEmail', (SELECT "email" FROM "User" WHERE "id" = '${LEGACY_IDS.user}'),
      'legacyStory', (SELECT "storyText" FROM "GameTurn" WHERE "id" = '${LEGACY_IDS.turn}'),
      'legacySessionStatus', (SELECT "status"::text FROM "AuthSession" WHERE "id" = '${LEGACY_IDS.session}'),
      'legacyAccessExpiryUtc', (
        SELECT to_char("accessTokenExpiresAt" AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"')
        FROM "AuthSession" WHERE "id" = '${LEGACY_IDS.session}'
      ),
      'accessExpiryNulls', (SELECT COUNT(*) FROM "AuthSession" WHERE "accessTokenExpiresAt" IS NULL),
      'accessExpiryIndexExists', to_regclass('public."AuthSession_userId_status_accessTokenExpiresAt_idx"') IS NOT NULL,
      'ephemeralProviderColumnExists', EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'GenerationProviderRequest'
          AND column_name = 'ephemeralModelProfileRevisionId'
      ),
      'ephemeralAttemptColumnExists', EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'GenerationAttempt'
          AND column_name = 'ephemeralModelProfileRevisionId'
      ),
      'ephemeralAttemptShapeConstraintExists', EXISTS (
        SELECT 1
        FROM pg_constraint constraint_row
        JOIN pg_class table_row ON table_row.oid = constraint_row.conrelid
        JOIN pg_namespace schema_row ON schema_row.oid = table_row.relnamespace
        WHERE schema_row.nspname = 'public'
          AND table_row.relname = 'GenerationAttempt'
          AND constraint_row.conname = 'GenerationAttempt_ephemeral_revision_shape'
          AND constraint_row.contype = 'c'
      ),
      'missingRequiredTables', (
        SELECT COALESCE(json_agg(required.name ORDER BY required.name), '[]'::json)
        FROM (VALUES
          ('AdventureLegacy'), ('GenerationAttempt'), ('GenerationProviderRequest'),
          ('QuotaPlanRevision'), ('World'), ('WorldRevision')
        ) AS required(name)
        WHERE to_regclass('public."' || required.name || '"') IS NULL
      ),
      'orphanCharacters', (
        SELECT COUNT(*) FROM "Character" character
        LEFT JOIN "User" account ON account."id" = character."userId"
        WHERE account."id" IS NULL
      ),
      'orphanAdventures', (
        SELECT COUNT(*) FROM "GameSession" adventure
        LEFT JOIN "Character" character ON character."id" = adventure."characterId"
        WHERE character."id" IS NULL
      ),
      'orphanTurns', (
        SELECT COUNT(*) FROM "GameTurn" turn_row
        LEFT JOIN "GameSession" adventure ON adventure."id" = turn_row."sessionId"
        WHERE adventure."id" IS NULL
      )
    );
  `;
}

function validateInitialLegacyState(state) {
  assert.equal(state.flywayHistoryExists, false, 'legacy baseline must not already be Flyway-owned');
  assert.equal(state.accessExpiryExists, false, 'tracked Prisma 0_init must predate access-token expiry');
  assert.equal(state.userId, LEGACY_IDS.user);
  assert.equal(Number(state.sessionCount), 1);
  assert.equal(Number(state.adventureCount), 1);
  assert.equal(Number(state.turnCount), 1);
}

function validateMigratedState(state, expectedVersions) {
  assert.equal(state.latestVersion, expectedVersions.at(-1));
  assert.equal(Number(state.historyRows), expectedVersions.length);
  assert.equal(Number(state.failedMigrations), 0);
  assert.equal(Number(state.baselineRows), 1);
  assert.deepEqual(state.appliedVersions, expectedVersions);
  assert.deepEqual(
    Object.fromEntries(Object.entries(state.legacyRows).map(([key, value]) => [key, Number(value)])),
    {
      users: 1,
      profiles: 1,
      sessions: 1,
      usage: 1,
      worlds: 1,
      characters: 1,
      adventures: 1,
      turns: 1,
      llmLogs: 1,
      auditLogs: 1,
    },
  );
  assert.equal(state.legacyEmail, 'legacy-replay@example.invalid');
  assert.equal(state.legacyStory, 'The legacy journey continues.');
  assert.equal(state.legacySessionStatus, 'ACTIVE');
  assert.equal(state.legacyAccessExpiryUtc, '2026-06-02T00:00:00.000Z');
  assert.equal(Number(state.accessExpiryNulls), 0);
  assert.equal(state.accessExpiryIndexExists, true);
  assert.equal(state.ephemeralProviderColumnExists, true);
  assert.equal(state.ephemeralAttemptColumnExists, true);
  assert.equal(state.ephemeralAttemptShapeConstraintExists, true);
  assert.deepEqual(state.missingRequiredTables, []);
  assert.equal(Number(state.orphanCharacters), 0);
  assert.equal(Number(state.orphanAdventures), 0);
  assert.equal(Number(state.orphanTurns), 0);
}

function printUsage() {
  console.log(`Usage: node scripts/legacy-db-replay.mjs [--plan]\n\n` +
    'Without arguments, creates one labeled PostgreSQL 16 container on a random loopback port,\n' +
    'loads the tracked Prisma 0_init baseline and synthetic fixture, migrates twice, verifies,\n' +
    'and removes the container. No external database URL or container name is accepted.');
}

export async function main(argv = process.argv.slice(2)) {
  const allowed = new Set(['--help', '--plan']);
  for (const argument of argv) {
    if (!allowed.has(argument)) throw new Error(`Unknown argument: ${argument}`);
  }
  if (argv.includes('--help')) {
    printUsage();
    return;
  }

  const baseline = assertLegacyBaselineMatches();
  const migrations = discoverVersionedMigrations();
  const expectedVersions = migrations.map(({ version }) => version);
  const fingerprint = migrationFingerprint(migrations);
  const plan = {
    baseline: 'prisma/migrations/0_init/migration.sql',
    baselineSha256: baseline.prismaSha256,
    flywayBaselineVersion: '1',
    targetFlywayVersion: expectedVersions.at(-1),
    migrationCount: expectedVersions.length,
    postgresImage: POSTGRES_IMAGE,
    storage: 'container tmpfs (no volume)',
    publishedAddress: '127.0.0.1:<random>',
    externalDatabaseAccepted: false,
  };
  if (argv.includes('--plan')) {
    console.log(JSON.stringify(plan, null, 2));
    return;
  }

  run('docker', ['info', '--format', '{{.ServerVersion}}']);
  run('docker', ['image', 'inspect', POSTGRES_IMAGE], { quiet: true });
  run('mvn', ['-version']);
  run('java', ['-version']);
  buildServerJar(fingerprint);

  const runId = randomUUID();
  const containerName = `intavern-legacy-replay-${runId.slice(0, 8)}`;
  const password = randomBytes(24).toString('hex');
  let containerId;
  let signalExit = false;
  const cleanupOnSignal = (signal) => {
    if (signalExit) return;
    signalExit = true;
    console.error(`Received ${signal}; removing owned replay container.`);
    removeOwnedContainer(containerId || containerName, runId);
    process.exit(signal === 'SIGINT' ? 130 : 143);
  };
  process.once('SIGINT', cleanupOnSignal);
  process.once('SIGTERM', cleanupOnSignal);

  try {
    containerId = run(
      'docker',
      [
        'run', '--detach', '--rm', '--pull=never',
        '--name', containerName,
        '--label', `${REPLAY_LABEL}=${runId}`,
        '--publish', '127.0.0.1::5432',
        '--tmpfs', '/var/lib/postgresql/data:rw,noexec,nosuid,size=512m',
        '--env', 'POSTGRES_DB', '--env', 'POSTGRES_USER', '--env', 'POSTGRES_PASSWORD',
        POSTGRES_IMAGE,
      ],
      {
        env: {
          ...process.env,
          POSTGRES_DB: DATABASE_NAME,
          POSTGRES_USER: DATABASE_USER,
          POSTGRES_PASSWORD: password,
        },
      },
    ).stdout.trim();
    if (!containerId) throw new Error('Docker did not return a replay container id');
    assertContainerOwnership(containerId, runId);
    await waitForPostgres(containerId);
    const port = parseLoopbackPublishedPort(
      run('docker', ['port', containerId, '5432/tcp'], { quiet: true }).stdout,
    );

    psql(containerId, readFileSync(PRISMA_BASELINE, 'utf8'));
    psql(containerId, readFileSync(LEGACY_FIXTURE, 'utf8'));
    validateInitialLegacyState(queryJson(containerId, legacyStateSql()));

    console.log(`Replaying Flyway V2-V${expectedVersions.at(-1)} against isolated PostgreSQL on 127.0.0.1:${port}`);
    runFlywayThroughJava(port, password);
    const first = queryJson(containerId, migratedStateSql());
    validateMigratedState(first, expectedVersions);

    console.log('Re-running the same migration path to prove idempotency.');
    runFlywayThroughJava(port, password);
    const second = queryJson(containerId, migratedStateSql());
    validateMigratedState(second, expectedVersions);
    assert.deepEqual(second, first, 'second migration run changed schema history or durable fixture data');

    console.log(JSON.stringify({
      status: 'passed',
      ...plan,
      replayContainer: containerName,
      latestFlywayVersion: second.latestVersion,
      historyRows: Number(second.historyRows),
      durableLegacyRowsVerified: Object.keys(second.legacyRows).length,
      idempotentSecondRun: true,
      currentStackTouched: false,
    }, null, 2));
  } finally {
    process.removeListener('SIGINT', cleanupOnSignal);
    process.removeListener('SIGTERM', cleanupOnSignal);
    removeOwnedContainer(containerId || containerName, runId);
  }
}

const invokedUrl = process.argv[1] ? pathToFileURL(resolve(process.argv[1])).href : '';
if (invokedUrl === import.meta.url) {
  main().catch((error) => {
    console.error(error.stack || error.message);
    process.exitCode = 1;
  });
}
