import test from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import {
  CUTOVER_STAGES,
  buildPlan,
  createCutover,
  createRunner,
  parseArgs,
  resolveConfig,
  rewindRuntimeStagesForResume,
} from './java-cutover.mjs';

function fakeConfig(runtimeDir) {
  writeFileSync(join(runtimeDir, 'config.env'), '# test config\n');
  writeFileSync(join(runtimeDir, 'compose.yml'), 'services: {}\n');
  return {
    ...resolveConfig({ runtimeDir, configFile: 'unused' }, runtimeDir),
    ROOT_DIR: runtimeDir,
    CONFIG_FILE: join(runtimeDir, 'config.env'),
    STACK_COMPOSE_FILE: join(runtimeDir, 'compose.yml'),
    STACK_LOG_DIR: join(runtimeDir, 'logs'),
    CUTOVER_RECOVERY_DIR: join(runtimeDir, 'recovery'),
    API_RUNTIME: 'java',
    SPRING_PROFILES_ACTIVE: 'local',
    POSTGRES_HOST: '127.0.0.1',
    POSTGRES_PORT: '5432',
    POSTGRES_DB: 'intavern',
    POSTGRES_USER: 'intavern',
    POSTGRES_PASSWORD: 'secret',
    API_BASE_URL: 'http://127.0.0.1:3100',
    WEB_BASE_URL: 'http://127.0.0.1:5173',
    MINIO_BACKUP_ENABLED: 'false',
    CUTOVER_E2E_COMMAND: 'true',
    CUTOVER_SMOKE_COMMAND: 'true',
    CUTOVER_DRAIN_TIMEOUT_SECONDS: '1',
    CUTOVER_DRAIN_POLL_MS: '1',
    CUTOVER_MIN_FREE_BYTES: '0',
  };
}

function scriptedRunner(runtimeDir, { failMigrate = false, activeAttempts = 0 } = {}) {
  const commands = [];
  let migrationFailed = false;
  return {
    commands,
    runner: createRunner({
      execute(command, args) {
        commands.push([command, ...args]);
        if (failMigrate && command === 'bash' && args.some((arg) => arg.includes('migration-only=true')) && !migrationFailed) {
          migrationFailed = true;
          throw new Error('synthetic migration failure');
        }
        if (command === 'mvn' && args.includes('verify')) {
          mkdirSync(join(runtimeDir, 'apps/server-java/target'), { recursive: true });
          writeFileSync(join(runtimeDir, 'apps/server-java/target/interactive-narrative-tavern-server.jar'), 'jar');
        }
        if (command === 'pg_dump') {
          const file = args[args.indexOf('--file') + 1];
          mkdirSync(join(file, '..'), { recursive: true });
          writeFileSync(file, 'dump');
        }
        if (command === 'psql' && args.includes('-f')) {
          return {
            status: 0,
            stdout: JSON.stringify({
              counts: { flyway_version: 'v21' },
              checks: {
                active_auth_sessions: 0,
                orphan_game_sessions: 0,
                orphan_game_turns: 0,
                orphan_generation_attempts: 0,
                orphan_quota_usage: 0,
                running_generation_jobs: 0,
              },
              samples: {},
            }),
            stderr: '',
          };
        }
        if (command === 'psql' && args.some((arg) => arg.includes('GenerationAttempt'))) {
          return { status: 0, stdout: `${activeAttempts}\n`, stderr: '' };
        }
        if (command === 'git' && args.includes('rev-parse')) {
          return { status: 0, stdout: 'abc123\n', stderr: '' };
        }
        return { status: 0, stdout: '0\n', stderr: '' };
      },
    }),
  };
}

test('parseArgs rejects unsafe mode combinations', () => {
  assert.throws(() => parseArgs(['--dry-run', '--resume']), /cannot be combined/);
  assert.throws(() => parseArgs(['--resume', '--restore', 'recovery']), /cannot be combined/);
  assert.throws(() => parseArgs(['--restore']), /requires a value/);
});

test('the executable CLI renders a dry-run plan', () => {
  const result = spawnSync(process.execPath, ['scripts/java-cutover.mjs', '--dry-run'], {
    cwd: process.cwd(),
    encoding: 'utf8',
  });
  assert.equal(result.status, 0, result.stderr);
  assert.match(result.stdout, /"mode": "dry-run"/);
});

test('dry-run returns the complete checkpoint plan without writing state', () => {
  const runtimeDir = mkdtempSync(join(tmpdir(), 'intavern-cutover-'));
  const config = fakeConfig(runtimeDir);
  const runner = createRunner({ dryRun: true });
  const result = createCutover({ options: { dryRun: true }, config, runner }).execute();
  assert.deepEqual(result.stages.map((stage) => stage.stage), CUTOVER_STAGES);
  assert.equal(result.mode, 'dry-run');
  assert.equal(existsSync(join(runtimeDir, 'cutover-state.json')), false);
});

test('a failure after maintenance leaves FAILED state and preserves the lock', () => {
  const runtimeDir = mkdtempSync(join(tmpdir(), 'intavern-cutover-'));
  const config = fakeConfig(runtimeDir);
  const commands = [];
  const runner = createRunner({
    execute(command, args) {
      commands.push([command, ...args]);
      if (command === 'mvn') throw new Error('synthetic build failure');
      if (command === 'pg_dump') {
        const file = args[args.indexOf('--file') + 1];
        mkdirSync(join(file, '..'), { recursive: true });
        writeFileSync(file, 'dump');
      }
      return { status: 0, stdout: '0\n', stderr: '' };
    },
  });
  const options = { configFile: 'unused', runtimeDir, dryRun: false, resume: false, restore: null };
  assert.throws(() => createCutover({ options, config, runner }).execute(), /synthetic build failure/);
  const state = JSON.parse(readFileSync(join(runtimeDir, 'cutover-state.json'), 'utf8'));
  assert.equal(state.status, 'FAILED');
  assert.deepEqual(state.completedStages, ['preflight', 'maintenance-lock', 'stop-apps', 'backup']);
  assert.equal(existsSync(join(runtimeDir, 'maintenance.lock')), true);
  assert.ok(commands.some((command) => command.join(' ').includes('stack-stop-apps.sh')));
});

test('a successful cutover records every stage and removes the maintenance lock', () => {
  const runtimeDir = mkdtempSync(join(tmpdir(), 'intavern-cutover-'));
  const config = fakeConfig(runtimeDir);
  const scripted = scriptedRunner(runtimeDir);
  const options = { configFile: 'unused', runtimeDir, dryRun: false, resume: false, restore: null };
  const state = createCutover({ options, config, runner: scripted.runner }).execute();
  assert.equal(state.status, 'COMPLETED');
  assert.deepEqual(state.completedStages, CUTOVER_STAGES);
  assert.equal(existsSync(join(runtimeDir, 'maintenance.lock')), false);
  assert.equal(state.validation.checks.running_generation_jobs, 0);
  assert.equal(state.smoke.journeyCommandConfigured, true);
  assert.equal(state.finalEvidence.gitRevision, 'abc123');
  assert.ok(existsSync(join(runtimeDir, 'reports', `${state.runId}.json`)));
  assert.ok(scripted.commands.some((command) => command.join(' ').includes('mvn -f')));
  const migrationCommand = scripted.commands.find(
    (command) => command[0] === 'bash' && command.join(' ').includes('migration-only=true'),
  );
  assert.match(migrationCommand.join(' '), /--intavern\.runtime\.role=API/);
  assert.match(migrationCommand.join(' '), /--intavern\.generation-recovery\.scheduling-enabled=false/);
  const deploymentCommand = scripted.commands.find(
    (command) => command[0] === 'bash' && command.some((part) => part.endsWith('stack-deploy.sh')),
  );
  assert.doesNotMatch(deploymentCommand.join(' '), /intavern\.runtime\.role/);
});

test('resume continues a failed migration without repeating completed checkpoints', () => {
  const runtimeDir = mkdtempSync(join(tmpdir(), 'intavern-cutover-'));
  const config = fakeConfig(runtimeDir);
  const first = scriptedRunner(runtimeDir, { failMigrate: true });
  const options = { configFile: 'unused', runtimeDir, dryRun: false, resume: false, restore: null };
  assert.throws(() => createCutover({ options, config, runner: first.runner }).execute(), /synthetic migration failure/);
  const failed = JSON.parse(readFileSync(join(runtimeDir, 'cutover-state.json'), 'utf8'));
  assert.equal(failed.status, 'FAILED');
  assert.deepEqual(failed.completedStages, ['preflight', 'maintenance-lock', 'stop-apps', 'backup', 'build-test']);
  const second = scriptedRunner(runtimeDir);
  const resumed = createCutover({
    options: { ...options, resume: true },
    config,
    runner: second.runner,
  }).execute();
  assert.equal(resumed.status, 'COMPLETED');
  assert.deepEqual(resumed.completedStages, CUTOVER_STAGES);
  assert.equal(second.commands.some((command) => command.join(' ').includes('stack-stop-apps.sh')), false);
});

test('explicit restore stops applications, restores data, and leaves an operator lock', () => {
  const runtimeDir = mkdtempSync(join(tmpdir(), 'intavern-cutover-'));
  const config = fakeConfig(runtimeDir);
  const recoveryDir = join(runtimeDir, 'recovery', 'manual');
  mkdirSync(recoveryDir, { recursive: true });
  writeFileSync(join(recoveryDir, 'postgres.dump'), 'dump');
  const scripted = scriptedRunner(runtimeDir);
  const restored = createCutover({
    options: { configFile: 'unused', runtimeDir, dryRun: false, resume: false, restore: 'recovery/manual' },
    config,
    runner: scripted.runner,
  }).execute();
  assert.equal(restored.status, 'RESTORED');
  assert.equal(existsSync(join(runtimeDir, 'maintenance.lock')), true);
  assert.ok(existsSync(restored.reportPath));
  assert.ok(scripted.commands.some((command) => command[0] === 'pg_restore'));
});

test('maintenance drain fails closed when an active attempt does not reach a safe boundary', () => {
  const runtimeDir = mkdtempSync(join(tmpdir(), 'intavern-cutover-'));
  const config = fakeConfig(runtimeDir);
  const scripted = scriptedRunner(runtimeDir, { activeAttempts: 1 });
  assert.throws(
    () => createCutover({
      options: { configFile: 'unused', runtimeDir, dryRun: false, resume: false, restore: null },
      config,
      runner: scripted.runner,
      sleeper: () => {},
    }).execute(),
    /Maintenance drain timed out/
  );
  assert.equal(existsSync(join(runtimeDir, 'maintenance.lock')), true);
});

test('plan marks state-changing stages explicitly', () => {
  const plan = buildPlan({});
  assert.equal(plan.find((stage) => stage.stage === 'preflight').destructive, false);
  assert.equal(plan.find((stage) => stage.stage === 'backup').destructive, true);
  assert.equal(plan.find((stage) => stage.stage === 'smoke').destructive, false);
});

test('resume rewinds the Java start stage after a post-start failure', () => {
  const state = {
    currentStage: 'smoke',
    completedStages: ['preflight', 'maintenance-lock', 'stop-apps', 'backup', 'build-test', 'migrate', 'validate-data', 'start-java'],
  };
  rewindRuntimeStagesForResume(state);
  assert.deepEqual(state.completedStages, ['preflight', 'maintenance-lock', 'stop-apps', 'backup', 'build-test', 'migrate', 'validate-data']);
});
