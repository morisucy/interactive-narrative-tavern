-- M1 needs two independently selectable Model Profiles so the Player can verify
-- between-turn switching while each Generation Attempt remains revision-pinned.
INSERT INTO "ModelProfile" ("id", "code", "name", "createdAt", "updatedAt")
VALUES ('model-profile-fast-local', 'FAST_LOCAL', '快速本地模型', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO "ModelProfileRevision" (
  "id", "modelProfileId", "revisionNo", "lifecycle", "profileKind", "capabilityTier",
  "outputContract", "providerRouteCodesJson", "contentHash", "maxTokensPerAttempt",
  "validatedAt", "activatedAt", "createdAt", "updatedAt"
) VALUES (
  'model-profile-fast-local-r1', 'model-profile-fast-local', 1, 'DRAFT', 'DEPLOYMENT_REGISTERED',
  'FAST', 'narrative-json-v1', '["local-primary"]'::jsonb, 'sha256:fast-local-r1', 4096,
  NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
);

INSERT INTO "QuotaPlanRevision" (
  "id", "quotaPlanId", "revisionNo", "lifecycle", "dailyTurnLimit", "dailyTokenLimit",
  "maxCharacterCount", "maxActiveAdventureCount", "canUploadCustomWorld",
  "eligibleModelProfileCodesJson", "contentHash", "validatedAt", "activatedAt", "retiredAt",
  "createdAt", "updatedAt"
)
SELECT
  root."id" || '-r2', root."id", 2, 'DRAFT', root."dailyTurnLimit", root."dailyTokenLimit",
  root."maxCharacterCount", root."maxActiveSessionCount", root."canUploadCustomWorld",
  '["STANDARD_LOCAL", "FAST_LOCAL"]'::jsonb,
  'sha256:' || lower(root."code") || '-r2', NULL, NULL, NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM "QuotaPlan" root;

INSERT INTO "QuotaPlanLimit" (
  "id", "quotaPlanRevisionId", "metric", "windowUnit", "windowSize", "limitAmount", "createdAt"
)
SELECT limit_row."id" || '-r2', target_revision."id", limit_row."metric", limit_row."windowUnit",
  limit_row."windowSize", limit_row."limitAmount", CURRENT_TIMESTAMP
FROM "QuotaPlanRevision" revision
JOIN "QuotaPlanRevision" target_revision
  ON target_revision."quotaPlanId" = revision."quotaPlanId" AND target_revision."revisionNo" = 2
JOIN "QuotaPlanLimit" limit_row ON limit_row."quotaPlanRevisionId" = revision."id"
WHERE revision."revisionNo" = 1;
