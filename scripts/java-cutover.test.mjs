import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, mkdtempSync, readFileSync } from 'node:fs';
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
  return {
    ...resolveConfig({ runtimeDir, configFile: 'unused' }, runtimeDir),
    ROOT_DIR: runtimeDir,
    CONFIG_FILE: join(runtimeDir, 'config.env'),
    STACK_COMPOSE_FILE: join(runtimeDir, 'compose.yml'),
    STACK_LOG_DIR: join(runtimeDir, 'logs'),
    API_RUNTIME: 'java',
    SPRING_PROFILES_ACTIVE: 'local',
    POSTGRES_HOST: '127.0.0.1',
    POSTGRES_PORT: '5432',
    POSTGRES_DB: 'intavern',
    POSTGRES_USER: 'intavern',
    POSTGRES_PASSWORD: 'secret',
    API_BASE_URL: 'http://127.0.0.1:3000',
    WEB_BASE_URL: 'http://127.0.0.1:5173',
    MINIO_BACKUP_ENABLED: 'false',
    CUTOVER_E2E_COMMAND: 'true',
  };
}

test('parseArgs rejects unsafe mode combinations', () => {
  assert.throws(() => parseArgs(['--dry-run', '--resume']), /cannot be combined/);
  assert.throws(() => parseArgs(['--resume', '--restore', 'recovery']), /cannot be combined/);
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
      if (command === 'sh' && args.join(' ').includes('command -v')) return { status: 0, stdout: '', stderr: '' };
      if (command === 'docker') return { status: 0, stdout: '', stderr: '' };
      if (command === 'psql') return { status: 0, stdout: '', stderr: '' };
      if (command === 'pg_dump' || command === 'pg_restore') return { status: 0, stdout: '', stderr: '' };
      if (command === 'bash' && args.some((arg) => arg.includes('stack-stop-apps.sh'))) return { status: 0, stdout: '', stderr: '' };
      if (command === 'bash' && args.some((arg) => arg.includes('render-stack-config.sh'))) return { status: 0, stdout: '', stderr: '' };
      if (command === 'mvn') throw new Error('synthetic build failure');
      throw Object.assign(new Error('synthetic build failure'), { status: 1 });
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
