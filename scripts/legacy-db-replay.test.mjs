import assert from 'node:assert/strict';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import test from 'node:test';

import {
  assertLegacyBaselineMatches,
  createReplayJavaEnvironment,
  discoverVersionedMigrations,
  parseLoopbackPublishedPort,
} from './legacy-db-replay.mjs';

test('tracked Prisma init is the exact Flyway V1 takeover baseline', () => {
  const metadata = assertLegacyBaselineMatches();

  assert.equal(metadata.identical, true);
  assert.equal(metadata.prismaSha256, metadata.flywayV1Sha256);
});

test('migration discovery sorts numeric versions and rejects duplicates', () => {
  const directory = mkdtempSync(join(tmpdir(), 'intavern-migrations-'));
  try {
    writeFileSync(join(directory, 'V1__one.sql'), 'SELECT 1;\n');
    writeFileSync(join(directory, 'V10__ten.sql'), 'SELECT 10;\n');
    writeFileSync(join(directory, 'V2__two.sql'), 'SELECT 2;\n');
    writeFileSync(join(directory, 'README.md'), 'ignored\n');

    assert.deepEqual(
      discoverVersionedMigrations(directory).map(({ version }) => version),
      ['1', '2', '10'],
    );

    writeFileSync(join(directory, 'V02__duplicate.sql'), 'SELECT 2;\n');
    assert.throws(
      () => discoverVersionedMigrations(directory),
      /Duplicate Flyway migration version 2/,
    );
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
});

test('published PostgreSQL port must be bound to IPv4 loopback', () => {
  assert.equal(parseLoopbackPublishedPort('127.0.0.1:49152\n'), 49152);
  assert.throws(() => parseLoopbackPublishedPort('0.0.0.0:49152\n'), /loopback/);
  assert.throws(() => parseLoopbackPublishedPort('[::]:49152\n'), /loopback/);
  assert.throws(() => parseLoopbackPublishedPort('127.0.0.1:not-a-port\n'), /published port/);
});

test('replay Java environment cannot inherit external Spring or JVM overrides', () => {
  const env = createReplayJavaEnvironment({
    PATH: '/safe/bin',
    JAVA_HOME: '/safe/jdk',
    SPRING_FLYWAY_URL: 'jdbc:postgresql://production.example/prod',
    SPRING_APPLICATION_JSON: '{"spring":{"datasource":{"url":"jdbc:postgresql://production.example/prod"}}}',
    JAVA_TOOL_OPTIONS: '-Dspring.flyway.url=jdbc:postgresql://production.example/prod',
    JDK_JAVA_OPTIONS: '-Dspring.datasource.url=jdbc:postgresql://production.example/prod',
    DATABASE_URL: 'postgresql://production.example/prod',
  }, 'jdbc:postgresql://127.0.0.1:49152/intavern_legacy_replay', 'isolated-password');

  assert.equal(env.PATH, '/safe/bin');
  assert.equal(env.JAVA_HOME, '/safe/jdk');
  assert.equal(env.SPRING_DATASOURCE_URL, 'jdbc:postgresql://127.0.0.1:49152/intavern_legacy_replay');
  assert.equal(env.SPRING_DATASOURCE_USERNAME, 'intavern_replay');
  assert.equal(env.SPRING_DATASOURCE_PASSWORD, 'isolated-password');
  assert.equal(env.INTAVERN_RUNTIME_ROLE, 'API');
  assert.equal(env.INTAVERN_GENERATION_JOB_SCHEDULING_ENABLED, 'false');
  assert.equal(env.SPRING_FLYWAY_URL, undefined);
  assert.equal(env.SPRING_APPLICATION_JSON, undefined);
  assert.equal(env.JAVA_TOOL_OPTIONS, undefined);
  assert.equal(env.JDK_JAVA_OPTIONS, undefined);
  assert.equal(env.DATABASE_URL, undefined);
});
