BEGIN;

-- Synthetic durable rows shaped exactly like the tracked Prisma 0_init schema.
-- These values are not runtime credentials and never leave the throwaway replay
-- container.
INSERT INTO "User" (
  "id", "email", "nickname", "passwordHash", "role", "status", "registerSource",
  "emailVerifiedAt", "createdAt", "updatedAt"
) VALUES (
  'cmlegacyadmin000000000000001',
  'legacy-replay@example.invalid',
  'Legacy Replay Admin',
  'not-a-runtime-password-hash',
  'ADMIN',
  'ACTIVE',
  'ADMIN_CREATED',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00'
);

INSERT INTO "PlayerProfile" (
  "id", "userId", "displayName", "preferencesJson", "locale", "timezone",
  "createdAt", "updatedAt"
) VALUES (
  'cmlegacyprofile0000000000001',
  'cmlegacyadmin000000000000001',
  'Legacy Replay Player',
  '{"source":"prisma-0-init"}'::jsonb,
  'zh-CN',
  'Asia/Shanghai',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00'
);

INSERT INTO "AuthSession" (
  "id", "userId", "sessionTokenHash", "refreshTokenHash", "deviceInfo",
  "status", "expiresAt", "lastActiveAt", "createdAt", "updatedAt"
) VALUES (
  'cmlegacysession0000000000001',
  'cmlegacyadmin000000000000001',
  'legacy-session-token-hash',
  'legacy-refresh-token-hash',
  '{"fixture":true}'::jsonb,
  'ACTIVE',
  TIMESTAMP '2026-07-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00'
);

INSERT INTO "UserUsageDaily" (
  "id", "userId", "usageDate", "turnCount", "promptTokens", "completionTokens",
  "createdAt", "updatedAt"
) VALUES (
  'cmlegacyusage00000000000001',
  'cmlegacyadmin000000000000001',
  TIMESTAMP '2026-06-01 00:00:00',
  1,
  120,
  80,
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00'
);

INSERT INTO "WorldTemplate" (
  "id", "type", "name", "theme", "sourceText", "configJson", "createdById",
  "status", "visibility", "versionNo", "moderationStatus", "publishedAt",
  "createdAt", "updatedAt"
) VALUES (
  'cmlegacyworld00000000000001',
  'CUSTOM',
  'Legacy Replay World',
  'legacy',
  'A durable legacy world fixture.',
  '{"schema":"legacy-v1","seed":42}'::jsonb,
  'cmlegacyadmin000000000000001',
  'ACTIVE',
  'PRIVATE',
  1,
  'APPROVED',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00'
);

INSERT INTO "Character" (
  "id", "userId", "worldTemplateId", "name", "className", "bio",
  "attributesJson", "talentsJson", "worldSnapshotJson", "status",
  "createdAt", "updatedAt"
) VALUES (
  'cmlegacycharacter00000000001',
  'cmlegacyadmin000000000000001',
  'cmlegacyworld00000000000001',
  'Legacy Hero',
  'Wayfarer',
  'A durable legacy character fixture.',
  '{"strength":7,"agility":6,"intelligence":8}'::jsonb,
  '["legacy-memory"]'::jsonb,
  '{"world":"Legacy Replay World"}'::jsonb,
  'ACTIVE',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00'
);

INSERT INTO "GameSession" (
  "id", "userId", "characterId", "worldTemplateId", "status", "roundCount",
  "currentAttributesJson", "pendingOptionsJson", "lastCheckpointTurnNo",
  "sessionSummary", "llmProvider", "llmModelName", "startedAt", "createdAt", "updatedAt"
) VALUES (
  'cmlegacyadventure00000000001',
  'cmlegacyadmin000000000000001',
  'cmlegacycharacter00000000001',
  'cmlegacyworld00000000000001',
  'ACTIVE',
  1,
  '{"strength":7,"agility":6,"intelligence":8}'::jsonb,
  '[{"id":"legacy-choice","text":"Continue"}]'::jsonb,
  1,
  'Legacy replay summary.',
  'legacy-provider',
  'legacy-model',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00',
  TIMESTAMP '2026-06-01 00:00:00'
);

INSERT INTO "GameTurn" (
  "id", "sessionId", "turnNo", "userActionType", "userActionText", "storyText",
  "optionsJson", "attributesBeforeJson", "attributesAfterJson", "requestTraceId",
  "promptVersion", "createdAt"
) VALUES (
  'cmlegacyturn0000000000000001',
  'cmlegacyadventure00000000001',
  1,
  'OPTION',
  'Continue',
  'The legacy journey continues.',
  '[{"id":"legacy-choice-2","text":"Advance"}]'::jsonb,
  '{"strength":7}'::jsonb,
  '{"strength":8}'::jsonb,
  'legacy-trace-1',
  'legacy-prompt-v1',
  TIMESTAMP '2026-06-01 00:01:00'
);

INSERT INTO "LlmRequestLog" (
  "id", "sessionId", "turnId", "provider", "modelName", "requestPayloadJson",
  "responsePayloadJson", "promptTokens", "completionTokens", "latencyMs", "status", "createdAt"
) VALUES (
  'cmlegacyllmlog0000000000001',
  'cmlegacyadventure00000000001',
  'cmlegacyturn0000000000000001',
  'legacy-provider',
  'legacy-model',
  '{"prompt":"fixture"}'::jsonb,
  '{"content":"fixture"}'::jsonb,
  120,
  80,
  500,
  'SUCCESS',
  TIMESTAMP '2026-06-01 00:01:00'
);

INSERT INTO "AuditLog" (
  "id", "operatorUserId", "action", "targetType", "targetId", "requestId", "detailJson", "createdAt"
) VALUES (
  'cmlegacyaudit00000000000001',
  'cmlegacyadmin000000000000001',
  'legacy.fixture.created',
  'GameSession',
  'cmlegacyadventure00000000001',
  'legacy-request-1',
  '{"source":"legacy-replay"}'::jsonb,
  TIMESTAMP '2026-06-01 00:02:00'
);

COMMIT;
