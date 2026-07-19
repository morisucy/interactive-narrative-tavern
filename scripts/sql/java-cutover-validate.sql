SELECT json_build_object(
  'counts', json_build_object(
    'accounts', (SELECT COUNT(*) FROM "User"),
    'profiles', (SELECT COUNT(*) FROM "PlayerProfile"),
    'adventures', (SELECT COUNT(*) FROM "GameSession"),
    'characters', (SELECT COUNT(*) FROM "Character"),
    'turns', (SELECT COUNT(*) FROM "GameTurn"),
    'worlds', (SELECT COUNT(*) FROM "WorldTemplate"),
    'assets', (SELECT COUNT(*) FROM "AssetObject"),
    'audit_logs', (SELECT COUNT(*) FROM "AuditLog"),
    'usage_rows', (SELECT COUNT(*) FROM "QuotaUsage"),
    'quarantine', (SELECT COUNT(*) FROM "MigrationQuarantine"),
    'flyway_version', (SELECT COALESCE((SELECT "version" FROM "flyway_schema_history" WHERE "success" = TRUE ORDER BY "installed_rank" DESC LIMIT 1), 'none'))
  ),
  'checks', json_build_object(
    'active_auth_sessions', (SELECT COUNT(*) FROM "AuthSession" WHERE "status" = 'ACTIVE'),
    'orphan_game_sessions', (
      SELECT COUNT(*) FROM "GameSession" session
      LEFT JOIN "Character" character ON character."id" = session."characterId"
      WHERE character."id" IS NULL
    ),
    'orphan_game_turns', (
      SELECT COUNT(*) FROM "GameTurn" turn_row
      LEFT JOIN "GameSession" session ON session."id" = turn_row."sessionId"
      WHERE session."id" IS NULL
    ),
    'orphan_generation_attempts', (
      SELECT COUNT(*) FROM "GenerationAttempt" attempt
      LEFT JOIN "GameSession" session ON session."id" = attempt."adventureId"
      WHERE session."id" IS NULL
    ),
    'orphan_quota_usage', (
      SELECT COUNT(*) FROM "QuotaUsage" usage_row
      LEFT JOIN "GenerationAttempt" attempt ON attempt."id" = usage_row."attemptId"
      WHERE attempt."id" IS NULL
    ),
    'running_generation_jobs', (SELECT COUNT(*) FROM "GenerationJob" WHERE "status" = 'RUNNING')
  ),
  'samples', json_build_object(
    'accounts', (
      SELECT md5(COALESCE(string_agg(sample."id" || ':' || sample."nickname", '|' ORDER BY sample."id"), ''))
      FROM (SELECT "id", "nickname" FROM "User" ORDER BY "id" LIMIT 20) sample
    ),
    'adventures', (
      SELECT md5(COALESCE(string_agg(sample."id" || ':' || sample."status", '|' ORDER BY sample."id"), ''))
      FROM (SELECT "id", "status" FROM "GameSession" ORDER BY "id" LIMIT 20) sample
    )
  )
);
