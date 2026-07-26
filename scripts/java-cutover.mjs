#!/usr/bin/env node

import {
  accessSync,
  constants as fsConstants,
  existsSync,
  mkdirSync,
  readFileSync,
  renameSync,
  rmSync,
  statfsSync,
  statSync,
  writeFileSync,
} from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { randomUUID } from 'node:crypto';
import { spawnSync } from 'node:child_process';
import { pathToFileURL } from 'node:url';

export const CUTOVER_STAGES = [
  'preflight',
  'maintenance-lock',
  'stop-apps',
  'backup',
  'build-test',
  'migrate',
  'validate-data',
  'start-java',
  'smoke',
  'report',
];

const DEFAULT_CONFIG = 'config/local-stack.env';
const STATE_FILE = 'cutover-state.json';
const LOCK_FILE = 'maintenance.lock';
const REPORT_DIR = 'reports';

export function parseArgs(argv) {
  const options = {
    configFile: DEFAULT_CONFIG,
    dryRun: false,
    resume: false,
    restore: null,
    runtimeDir: null,
  };
  for (let index = 0; index < argv.length; index += 1) {
    const argument = argv[index];
    if (argument === '--dry-run') options.dryRun = true;
    else if (argument === '--resume') options.resume = true;
    else if (argument === '--config') options.configFile = nextArgument(argv, ++index, argument);
    else if (argument === '--runtime-dir') options.runtimeDir = nextArgument(argv, ++index, argument);
    else if (argument === '--restore') options.restore = nextArgument(argv, ++index, argument);
    else if (argument === '--help' || argument === '-h') options.help = true;
    else throw new Error(`Unknown argument: ${argument}`);
  }
  if (options.dryRun && (options.resume || options.restore)) {
    throw new Error('--dry-run cannot be combined with --resume or --restore.');
  }
  if (options.resume && options.restore) {
    throw new Error('--resume cannot be combined with --restore.');
  }
  return options;
}

function nextArgument(argv, index, option) {
  const value = argv[index];
  if (!value || value.startsWith('--')) throw new Error(`${option} requires a value.`);
  return value;
}

export function readEnvFile(file) {
  const values = {};
  if (!existsSync(file)) return values;
  for (const line of readFileSync(file, 'utf8').split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const separator = trimmed.indexOf('=');
    if (separator <= 0) continue;
    const key = trimmed.slice(0, separator).trim();
    let value = trimmed.slice(separator + 1).trim();
    if ((value.startsWith('"') && value.endsWith('"')) || (value.startsWith("'") && value.endsWith("'"))) {
      value = value.slice(1, -1);
    }
    values[key] = value;
  }
  return values;
}

export function resolveConfig(options, rootDir = process.cwd()) {
  const configFile = resolve(rootDir, options.configFile);
  const configured = readEnvFile(configFile);
  const values = { ...configured };
  const runtimeDir = options.runtimeDir
    ? resolve(rootDir, options.runtimeDir)
    : resolve(rootDir, values.STACK_RUNTIME_DIR || '.runtime');
  const projectRoot = resolve(rootDir, values.STACK_PROJECT_ROOT || rootDir);
  const composeFile = resolve(projectRoot, values.STACK_COMPOSE_FILE || 'infra/docker-compose.yml');
  const adminPort = values.ADMIN_PORT || '5174';
  const adminHost = values.ADMIN_HOST || '127.0.0.1';
  return {
    ...values,
    ROOT_DIR: projectRoot,
    CONFIG_FILE: configFile,
    STACK_RUNTIME_DIR: runtimeDir,
    STACK_LOG_DIR: resolve(projectRoot, values.STACK_LOG_DIR || join(runtimeDir, 'logs')),
    STACK_COMPOSE_FILE: composeFile,
    CUTOVER_RECOVERY_DIR: resolve(projectRoot, values.CUTOVER_RECOVERY_DIR || join(runtimeDir, 'recovery')),
    ADMIN_BASE_URL: values.ADMIN_BASE_URL || `http://${adminHost}:${adminPort}`,
    CUTOVER_E2E_COMMAND: values.CUTOVER_E2E_COMMAND || '',
    CUTOVER_SMOKE_COMMAND: values.CUTOVER_SMOKE_COMMAND || '',
    CUTOVER_DRAIN_TIMEOUT_SECONDS: values.CUTOVER_DRAIN_TIMEOUT_SECONDS || '120',
    CUTOVER_DRAIN_POLL_MS: values.CUTOVER_DRAIN_POLL_MS || '1000',
    CUTOVER_MIN_FREE_BYTES: values.CUTOVER_MIN_FREE_BYTES || String(256 * 1024 * 1024),
    MINIO_BACKUP_ENABLED: values.MINIO_BACKUP_ENABLED || 'true',
  };
}

export function buildPlan(config) {
  return CUTOVER_STAGES.map((stage) => ({
    stage,
    purpose: stagePurpose(stage),
    destructive: ['maintenance-lock', 'stop-apps', 'backup', 'migrate', 'start-java'].includes(stage),
  }));
}

export function rewindRuntimeStagesForResume(state) {
  const startJavaIndex = state.completedStages.indexOf('start-java');
  if (startJavaIndex >= 0 && state.currentStage !== 'start-java') {
    state.completedStages = state.completedStages.slice(0, startJavaIndex);
  }
  return state;
}

export function createRunner({ dryRun = false, execute = defaultExecute, log = () => {} } = {}) {
  return {
    run(command, args = [], options = {}) {
      const printable = [command, ...args].join(' ');
      log(dryRun ? `[dry-run] ${printable}` : printable);
      if (dryRun) return { status: 0, stdout: '', stderr: '', dryRun: true };
      const result = execute(command, args, options);
      if (result.status !== 0) {
        const error = new Error(`Command failed (${result.status}): ${printable}`);
        error.command = printable;
        error.result = result;
        throw error;
      }
      return result;
    },
  };
}

export function createCutover({
  options,
  config,
  runner,
  clock = () => new Date(),
  sleeper = sleepSync,
} = {}) {
  const runtimeDir = config.STACK_RUNTIME_DIR;
  const statePath = join(runtimeDir, STATE_FILE);
  const lockPath = join(runtimeDir, LOCK_FILE);
  const reportDir = join(runtimeDir, REPORT_DIR);
  const now = () => clock().toISOString();
  const log = (message) => runner?.log?.(message);

  function readState() {
    if (!existsSync(statePath)) return null;
    return JSON.parse(readFileSync(statePath, 'utf8'));
  }

  function saveState(state) {
    if (options.dryRun) return;
    mkdirSync(runtimeDir, { recursive: true });
    atomicWrite(statePath, JSON.stringify(state, null, 2) + '\n');
  }

  function writeReport(state) {
    if (options.dryRun) return;
    mkdirSync(reportDir, { recursive: true });
    atomicWrite(join(reportDir, `${state.runId}.json`), JSON.stringify(state, null, 2) + '\n');
  }

  function runCommand(command, args, commandOptions = {}) {
    return runner.run(command, args, commandOptions);
  }

  function execute() {
    if (options.help) return { help: usage() };
    if (options.dryRun) {
      const plan = { mode: 'dry-run', configFile: config.CONFIG_FILE, stages: buildPlan(config) };
      log(JSON.stringify(plan, null, 2));
      return plan;
    }
    if (options.restore) return executeRestore(options.restore);

    const previous = readState();
    if (options.resume) {
      if (!previous || !['FAILED', 'RUNNING'].includes(previous.status)) {
        throw new Error('--resume requires a FAILED or interrupted RUNNING cutover state.');
      }
    } else if (previous && ['RUNNING', 'FAILED'].includes(previous.status)) {
      throw new Error('An unfinished cutover exists; use --resume or remove it after review.');
    } else if (previous?.status === 'COMPLETED') {
      throw new Error('Cutover is already completed; create a new explicit recovery run first.');
    }

    const state = options.resume ? previous : newState(config, now());
    state.stageResults ??= {};
    const startIndex = state.completedStages.length;
    state.status = 'RUNNING';
    state.updatedAt = now();
    saveState(state);

    try {
      for (let index = startIndex; index < CUTOVER_STAGES.length; index += 1) {
        const stage = CUTOVER_STAGES[index];
        const stageStartedAt = now();
        state.currentStage = stage;
        state.updatedAt = now();
        saveState(state);
        log(`== ${stage} ==`);
        try {
          const evidence = executeStage(stage, state);
          const completedAt = now();
          state.stageResults[stage] = {
            status: 'COMPLETED',
            startedAt: stageStartedAt,
            completedAt,
            durationMs: Math.max(0, Date.parse(completedAt) - Date.parse(stageStartedAt)),
            ...(evidence === undefined ? {} : { evidence }),
          };
        } catch (error) {
          const failedAt = now();
          state.stageResults[stage] = {
            status: 'FAILED',
            startedAt: stageStartedAt,
            failedAt,
            durationMs: Math.max(0, Date.parse(failedAt) - Date.parse(stageStartedAt)),
            error: error.message,
          };
          saveState(state);
          throw error;
        }
        state.completedStages.push(stage);
        state.currentStage = null;
        state.updatedAt = now();
        saveState(state);
      }
      state.status = 'COMPLETED';
      state.completedAt = now();
      state.updatedAt = state.completedAt;
      if (existsSync(lockPath)) rmSync(lockPath);
      saveState(state);
      writeReport(state);
      return state;
    } catch (error) {
      state.status = 'FAILED';
      state.failure = { message: error.message, stage: state.currentStage, at: now() };
      rewindRuntimeStagesForResume(state);
      state.updatedAt = now();
      if (state.completedStages.includes('maintenance-lock') || state.currentStage === 'maintenance-lock') {
        ensureMaintenanceLock(state);
        bestEffortStopApps();
      }
      saveState(state);
      writeReport(state);
      throw error;
    }
  }

  function executeStage(stage, state) {
    switch (stage) {
      case 'preflight': return preflight();
      case 'maintenance-lock': return maintenanceLock(state);
      case 'stop-apps': return stopApps();
      case 'backup': return backup(state);
      case 'build-test': return buildTest(state);
      case 'migrate': return migrate(state);
      case 'validate-data': return validateData(state);
      case 'start-java': return startJava(state);
      case 'smoke': return smoke(state);
      case 'report': return reportGate(state);
      default: throw new Error(`Unknown cutover stage: ${stage}`);
    }
  }

  function preflight() {
    validateConfig(config);
    const required = [
      'POSTGRES_HOST',
      'POSTGRES_PORT',
      'POSTGRES_DB',
      'POSTGRES_USER',
      'POSTGRES_PASSWORD',
      'API_BASE_URL',
      'WEB_BASE_URL',
    ];
    if (config.MINIO_BACKUP_ENABLED === 'true') {
      required.push(
        'MINIO_HOST',
        'MINIO_PORT',
        'MINIO_BUCKET',
        'MINIO_ROOT_USER',
        'MINIO_ROOT_PASSWORD',
      );
    }
    const missing = required.filter((key) => !config[key]);
    if (missing.length) throw new Error(`Missing cutover configuration: ${missing.join(', ')}`);
    if (config.API_RUNTIME !== 'java') throw new Error('Cutover requires API_RUNTIME=java; NestJS is never a cutover target.');
    if (config.INTAVERN_EMAIL_VERIFICATION_BYPASS === 'true' && config.SPRING_PROFILES_ACTIVE === 'prod') {
      throw new Error('Email verification bypass is unsafe in a production profile.');
    }
    if (config.INTAVERN_TEST_CONSOLE_ENABLED === 'true' && !['local', 'test'].includes(config.SPRING_PROFILES_ACTIVE)) {
      throw new Error('Test Console is unsafe outside local/test profiles.');
    }
    if (!config.CUTOVER_E2E_COMMAND) {
      throw new Error('CUTOVER_E2E_COMMAND must be configured for the responsive M1 gate.');
    }
    if (!config.CUTOVER_SMOKE_COMMAND) {
      throw new Error('CUTOVER_SMOKE_COMMAND must be configured for the post-start smoke gate.');
    }
    mkdirSync(config.CUTOVER_RECOVERY_DIR, { recursive: true });
    accessSync(config.CUTOVER_RECOVERY_DIR, fsConstants.W_OK);
    const freeBytes = availableBytes(config.CUTOVER_RECOVERY_DIR);
    const minimumFreeBytes = Number(config.CUTOVER_MIN_FREE_BYTES);
    if (freeBytes < minimumFreeBytes) {
      throw new Error(
        `Recovery target has insufficient free space: ${freeBytes} < ${minimumFreeBytes} bytes`
      );
    }
    runCommand('bash', [join(config.ROOT_DIR, 'scripts/render-stack-config.sh'), config.CONFIG_FILE]);
    for (const command of ['node', 'npm', 'mvn', 'docker', 'curl', 'psql', 'pg_dump', 'pg_restore', 'git']) {
      runCommand('sh', ['-c', `command -v ${command}`]);
    }
    runCommand('docker', ['compose', '-f', config.STACK_COMPOSE_FILE, 'config', '--quiet'], withConfigEnv(config));
    runCommand('psql', postgresArgs(config, ['-c', 'SELECT 1']), withDbEnv(config));
    const databaseSize = runCommand(
      'psql',
      postgresArgs(config, ['-t', '-A', '-c', 'SELECT pg_database_size(current_database())']),
      withDbEnv(config),
    );
    const databaseBytes = Number(databaseSize.stdout.trim());
    if (!Number.isSafeInteger(databaseBytes) || databaseBytes < 0) {
      throw new Error('Could not determine the PostgreSQL database size for the recovery preflight.');
    }
    if (databaseBytes + minimumFreeBytes > freeBytes) {
      throw new Error(
        `Recovery target cannot hold the database dump and safety margin: ${databaseBytes} + ${minimumFreeBytes} > ${freeBytes} bytes`
      );
    }
    if (config.MINIO_BACKUP_ENABLED === 'true') {
      runCommand('sh', ['-c', 'command -v mc']);
      runCommand('mc', ['ls', `cutover/${config.MINIO_BUCKET}`], withMinioEnv(config));
    }
    return { recoveryFreeBytes: freeBytes, databaseBytes };
  }

  function maintenanceLock(state) {
    mkdirSync(runtimeDir, { recursive: true });
    atomicWrite(lockPath, JSON.stringify({ runId: state.runId, createdAt: now(), reason: 'java-cutover' }) + '\n');
    const timeoutMs = Number(config.CUTOVER_DRAIN_TIMEOUT_SECONDS) * 1000;
    const pollMs = Number(config.CUTOVER_DRAIN_POLL_MS);
    const startedAt = Date.now();
    let activeAttempts = 0;
    do {
      const result = runCommand(
        'psql',
        postgresArgs(config, ['-t', '-A', '-c', 'SELECT COUNT(*) FROM "GenerationAttempt" WHERE "status" = \'STARTED\'']),
        withDbEnv(config),
      );
      activeAttempts = Number(result.stdout.trim());
      if (!Number.isSafeInteger(activeAttempts) || activeAttempts < 0) {
        throw new Error('Could not determine active Generation Attempts during maintenance drain.');
      }
      if (activeAttempts === 0) {
        return { activeAttempts: 0, waitedMs: Date.now() - startedAt };
      }
      if (Date.now() - startedAt >= timeoutMs) {
        throw new Error(`Maintenance drain timed out with ${activeAttempts} active Generation Attempt(s).`);
      }
      sleeper(Math.min(pollMs, Math.max(1, timeoutMs - (Date.now() - startedAt))));
    } while (true);
  }

  function ensureMaintenanceLock(state) {
    if (existsSync(lockPath)) return;
    mkdirSync(runtimeDir, { recursive: true });
    atomicWrite(lockPath, JSON.stringify({ runId: state.runId, createdAt: now(), reason: 'java-cutover-failure' }) + '\n');
  }

  function stopApps() {
    runCommand('bash', [join(config.ROOT_DIR, 'scripts/stack-stop-apps.sh'), config.CONFIG_FILE]);
  }

  function bestEffortStopApps() {
    try {
      runCommand('bash', [join(config.ROOT_DIR, 'scripts/stack-stop-apps.sh'), config.CONFIG_FILE]);
    } catch (error) {
      log(`Unable to stop apps during failure handling: ${error.message}`);
    }
  }

  function backup(state) {
    const backupDir = join(config.CUTOVER_RECOVERY_DIR, state.runId);
    mkdirSync(backupDir, { recursive: true });
    const dump = join(backupDir, 'postgres.dump');
    runCommand('pg_dump', [...postgresArgs(config), '--format=custom', '--file', dump], withDbEnv(config));
    runCommand('pg_restore', ['--list', dump], withDbEnv(config));
    if (config.MINIO_BACKUP_ENABLED === 'true') {
      const target = join(backupDir, 'minio');
      mkdirSync(target, { recursive: true });
      runCommand('mc', ['mirror', `cutover/${config.MINIO_BUCKET}`, target], withMinioEnv(config));
    }
    state.recoveryPoint = {
      directory: backupDir,
      postgresDump: dump,
      postgresDumpBytes: statSync(dump).size,
      minioDirectory: config.MINIO_BACKUP_ENABLED === 'true' ? join(backupDir, 'minio') : null,
      createdAt: now(),
    };
    saveState(state);
    return state.recoveryPoint;
  }

  function buildTest(state) {
    state.buildGates = [];
    const gates = [
      ['java-verify', () => runCommand('mvn', ['-f', join(config.ROOT_DIR, 'apps/server-java/pom.xml'), 'verify'])],
      ['openapi-drift', () => runCommand('npm', ['run', 'openapi:check'], { cwd: config.ROOT_DIR })],
      ['player-build', () => runCommand('npm', ['run', 'build'], { cwd: config.ROOT_DIR })],
      ['admin-build', () => runCommand('npm', ['run', 'build:admin'], { cwd: config.ROOT_DIR })],
      ['responsive-player-e2e', () => runCommand('bash', ['-lc', config.CUTOVER_E2E_COMMAND], { cwd: config.ROOT_DIR, ...withConfigEnv(config) })],
    ];
    for (const [name, command] of gates) {
      command();
      state.buildGates.push(name);
      saveState(state);
    }
    return { gates: state.buildGates };
  }

  function migrate(state) {
    const jar = join(config.ROOT_DIR, 'apps/server-java/target/interactive-narrative-tavern-server.jar');
    if (!existsSync(jar)) throw new Error(`Java migration JAR is missing after the build gate: ${jar}`);
    runCommand('bash', ['-lc', `set -a; source ${shellQuote(join(config.ROOT_DIR, 'apps/server-java/.env'))}; set +a; exec java -jar ${shellQuote(jar)} --spring.main.web-application-type=none --intavern.runtime.role=API --intavern.generation-recovery.scheduling-enabled=false --intavern.cutover.migration-only=true`], { cwd: config.ROOT_DIR });
    runCommand('psql', [...postgresArgs(config), '-v', `cutover_run_id=${state.runId}`, '-f', join(config.ROOT_DIR, 'scripts/sql/java-cutover-reconcile.sql')], withDbEnv(config));
    state.migration = { flywayAndStartupImport: true, reconciliation: true, completedAt: now() };
    saveState(state);
    return state.migration;
  }

  function validateData(state) {
    const output = join(runtimeDir, `validation-${state.runId}.json`);
    const result = runCommand('psql', [...postgresArgs(config), '-v', 'ON_ERROR_STOP=1', '-t', '-A', '-f', join(config.ROOT_DIR, 'scripts/sql/java-cutover-validate.sql')], withDbEnv(config));
    const rawReport = result.stdout.trim();
    let report;
    try {
      report = JSON.parse(rawReport);
    } catch (error) {
      throw new Error(`Validation SQL did not return one JSON report: ${error.message}`);
    }
    const violations = Object.entries(report.checks || {})
      .filter(([, value]) => Number(value) !== 0)
      .map(([name, value]) => `${name}=${value}`);
    if (violations.length) {
      throw new Error(`Durable data validation failed: ${violations.join(', ')}`);
    }
    atomicWrite(output, JSON.stringify({ runId: state.runId, capturedAt: now(), ...report }, null, 2) + '\n');
    state.validationReport = output;
    saveState(state);
    state.validation = report;
    saveState(state);
    return report;
  }

  function startJava() {
    runCommand('bash', [join(config.ROOT_DIR, 'scripts/stack-deploy.sh'), config.CONFIG_FILE], { cwd: config.ROOT_DIR });
    return { runtime: 'java', api: config.API_BASE_URL, web: config.WEB_BASE_URL, admin: config.ADMIN_BASE_URL };
  }

  function smoke(state) {
    if (existsSync(lockPath)) {
      rmSync(lockPath);
      state.maintenanceReleasedAt = now();
      saveState(state);
    }
    const urls = [`${config.API_BASE_URL}/api/health`, `${config.API_BASE_URL}/api/ready`, config.WEB_BASE_URL, config.ADMIN_BASE_URL];
    for (const url of urls) {
      runCommand('curl', ['-fsS', url]);
    }
    runCommand('bash', ['-lc', config.CUTOVER_SMOKE_COMMAND], { cwd: config.ROOT_DIR, ...withConfigEnv(config) });
    state.smoke = { urls, journeyCommandConfigured: true, completedAt: now() };
    saveState(state);
    return state.smoke;
  }

  function reportGate(state) {
    if (!state.recoveryPoint) throw new Error('No recovery point recorded.');
    if (!state.validationReport) throw new Error('No data validation report recorded.');
    if (!state.smoke) throw new Error('No post-start smoke report recorded.');
    const revision = runCommand('git', ['rev-parse', 'HEAD'], { cwd: config.ROOT_DIR }).stdout.trim();
    state.finalEvidence = {
      gitRevision: revision,
      schemaVersion: state.validation?.counts?.flyway_version || 'unknown',
      recoveryPoint: state.recoveryPoint,
      validation: state.validation,
      smoke: state.smoke,
    };
    saveState(state);
    return state.finalEvidence;
  }

  function executeRestore(recoveryPoint) {
    const directory = resolve(config.ROOT_DIR, recoveryPoint);
    const dump = join(directory, 'postgres.dump');
    if (!existsSync(dump)) throw new Error(`Recovery point is missing postgres.dump: ${directory}`);
    mkdirSync(runtimeDir, { recursive: true });
    atomicWrite(lockPath, JSON.stringify({ mode: 'restore', recoveryPoint, createdAt: now() }) + '\n');
    const reportPath = join(reportDir, `restore-${Date.now()}.json`);
    try {
      stopApps();
      runCommand('pg_restore', [...postgresArgs(config), '--clean', '--if-exists', '--exit-on-error', dump], withDbEnv(config));
      if (config.MINIO_BACKUP_ENABLED === 'true' && existsSync(join(directory, 'minio'))) {
        runCommand('mc', ['mirror', '--remove', '--overwrite', join(directory, 'minio'), `cutover/${config.MINIO_BUCKET}`], withMinioEnv(config));
      }
      const restored = { status: 'RESTORED', recoveryPoint: directory, restoredAt: now(), applications: 'stopped' };
      if (!options.dryRun) {
        mkdirSync(reportDir, { recursive: true });
        atomicWrite(reportPath, JSON.stringify(restored, null, 2) + '\n');
      }
      return { ...restored, reportPath };
    } catch (error) {
      ensureMaintenanceLock({ runId: `restore-${Date.now()}` });
      try {
        bestEffortStopApps();
      } catch {
        // Preserve the original restore error and the maintenance lock.
      }
      const failed = {
        status: 'RESTORE_FAILED',
        recoveryPoint: directory,
        failure: { message: error.message, at: now() },
        applications: 'stopped',
      };
      mkdirSync(reportDir, { recursive: true });
      atomicWrite(reportPath, JSON.stringify(failed, null, 2) + '\n');
      throw error;
    }
  }

  return { execute, readState, statePath, lockPath };
}

function newState(config, timestamp) {
  return {
    schemaVersion: 1,
    runId: randomUUID(),
    status: 'PLANNED',
    currentStage: null,
    completedStages: [],
    stageResults: {},
    startedAt: timestamp,
    updatedAt: timestamp,
    configFile: config.CONFIG_FILE,
    apiRuntime: 'java',
  };
}

function validateConfig(config) {
  const urls = ['API_BASE_URL', 'WEB_BASE_URL', 'ADMIN_BASE_URL'];
  for (const key of urls) {
    try {
      new URL(config[key]);
    } catch {
      throw new Error(`Invalid cutover URL: ${key}`);
    }
  }
  const numeric = [
    ['CUTOVER_DRAIN_TIMEOUT_SECONDS', 0],
    ['CUTOVER_DRAIN_POLL_MS', 1],
    ['CUTOVER_MIN_FREE_BYTES', 0],
  ];
  for (const [key, minimum] of numeric) {
    const value = Number(config[key]);
    if (!Number.isSafeInteger(value) || value < minimum) {
      throw new Error(`Invalid cutover configuration: ${key}`);
    }
  }
  if (!['true', 'false'].includes(String(config.MINIO_BACKUP_ENABLED))) {
    throw new Error('MINIO_BACKUP_ENABLED must be true or false.');
  }
  if (!config.ROOT_DIR || !existsSync(config.ROOT_DIR)) throw new Error(`Project root does not exist: ${config.ROOT_DIR}`);
  if (!config.STACK_COMPOSE_FILE || !existsSync(config.STACK_COMPOSE_FILE)) {
    throw new Error(`Compose file does not exist: ${config.STACK_COMPOSE_FILE}`);
  }
}

function availableBytes(directory) {
  const stats = statfsSync(directory);
  return Number(stats.bavail) * Number(stats.bsize);
}

function sleepSync(milliseconds) {
  if (milliseconds <= 0) return;
  const buffer = new SharedArrayBuffer(4);
  Atomics.wait(new Int32Array(buffer), 0, 0, milliseconds);
}

function postgresArgs(config, extra = []) {
  return ['--host', config.POSTGRES_HOST, '--port', config.POSTGRES_PORT, '--username', config.POSTGRES_USER, '--dbname', config.POSTGRES_DB, ...extra];
}

function withDbEnv(config) {
  return { env: { ...process.env, PGPASSWORD: config.POSTGRES_PASSWORD } };
}

function withConfigEnv(config) {
  const env = { ...process.env };
  for (const [key, value] of Object.entries(config)) {
    if (/^[A-Z][A-Z0-9_]*$/.test(key) && value !== undefined && value !== null) {
      env[key] = String(value);
    }
  }
  return { env };
}

function withMinioEnv(config) {
  const endpoint = config.S3_ENDPOINT || `http://${config.MINIO_HOST}:9000`;
  const scheme = endpoint.match(/^https?:\/\//)?.[0] || 'http://';
  const host = endpoint.slice(scheme.length);
  return {
    env: {
      ...process.env,
      MC_HOST_cutover: `${scheme}${encodeURIComponent(config.MINIO_ROOT_USER)}:${encodeURIComponent(config.MINIO_ROOT_PASSWORD)}@${host}`,
    },
  };
}

function defaultExecute(command, args, options = {}) {
  return spawnSync(command, args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], ...options });
}

function atomicWrite(file, content) {
  mkdirSync(dirname(file), { recursive: true });
  const temporary = `${file}.${process.pid}.tmp`;
  writeFileSync(temporary, content, { mode: 0o600 });
  renameSync(temporary, file);
}

function shellQuote(value) {
  return `'${String(value).replaceAll("'", "'\\''")}'`;
}

function stagePurpose(stage) {
  return {
    preflight: 'Validate configuration, tools, Docker, database, storage and unsafe test settings.',
    'maintenance-lock': 'Reject new writes and record the cutover owner.',
    'stop-apps': 'Stop application processes while keeping recovery dependencies available.',
    backup: 'Create and verify PostgreSQL and MinIO recovery points.',
    'build-test': 'Run Java, generated-client, Player, Admin and responsive gates.',
    migrate: 'Run Flyway and explicit session revoke/quarantine reconciliation.',
    'validate-data': 'Capture counts, constraints, sampled-content and schema validation evidence.',
    'start-java': 'Start the Java-only local stack.',
    smoke: 'Verify health, readiness, Player Web and Admin endpoints.',
    report: 'Require recovery and validation evidence before marking success.',
  }[stage];
}

function usage() {
  return [
    'Usage: node scripts/java-cutover.mjs [--config FILE] [--dry-run | --resume | --restore DIR]',
    '',
    'The cutover never starts NestJS or restores data automatically.',
  ].join('\n');
}

if (import.meta.url === pathToFileURL(resolve(process.argv[1])).href) {
  try {
    const options = parseArgs(process.argv.slice(2));
    const rootDir = resolve(dirname(new URL(import.meta.url).pathname), '..');
    const config = resolveConfig(options, rootDir);
    const runner = createRunner({ dryRun: options.dryRun, log: console.log });
    const result = createCutover({ options, config, runner }).execute();
    if (result?.help) console.log(result.help);
    else if (result) console.log(JSON.stringify(result, null, 2));
  } catch (error) {
    console.error(`Java cutover failed: ${error.message}`);
    process.exitCode = 1;
  }
}
