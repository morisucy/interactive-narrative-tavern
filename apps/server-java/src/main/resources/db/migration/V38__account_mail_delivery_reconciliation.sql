CREATE TABLE "AccountMailDeliveryReconciliation" (
  "deliveryId" TEXT NOT NULL,
  "accountId" TEXT NOT NULL,
  "purpose" TEXT NOT NULL,
  "decision" TEXT NOT NULL,
  "evidenceSource" TEXT NOT NULL,
  "evidenceReference" TEXT NOT NULL,
  "reason" TEXT NOT NULL,
  "priorFailureClass" TEXT NOT NULL,
  "priorErrorCode" TEXT NOT NULL,
  "resolutionAction" TEXT NOT NULL,
  "successorDeliveryId" TEXT,
  "operatorUserId" TEXT,
  "requestId" TEXT NOT NULL,
  "resolvedAt" TIMESTAMPTZ(3) NOT NULL,
  CONSTRAINT "AccountMailDeliveryReconciliation_pkey" PRIMARY KEY ("deliveryId"),
  CONSTRAINT "AccountMailDeliveryReconciliation_deliveryId_fkey"
    FOREIGN KEY ("deliveryId") REFERENCES "AccountMailDelivery"("id")
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "AccountMailDeliveryReconciliation_accountId_fkey"
    FOREIGN KEY ("accountId") REFERENCES "User"("id")
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT "AccountMailDeliveryReconciliation_successorDeliveryId_fkey"
    FOREIGN KEY ("successorDeliveryId") REFERENCES "AccountMailDelivery"("id")
    ON DELETE RESTRICT ON UPDATE CASCADE,
  CONSTRAINT "AccountMailDeliveryReconciliation_operatorUserId_fkey"
    FOREIGN KEY ("operatorUserId") REFERENCES "User"("id")
    ON DELETE SET NULL ON UPDATE CASCADE,
  CONSTRAINT "AccountMailDeliveryReconciliation_purpose_check"
    CHECK ("purpose" IN ('EMAIL_VERIFICATION', 'PASSWORD_RESET')),
  CONSTRAINT "AccountMailDeliveryReconciliation_decision_check"
    CHECK ("decision" IN ('CONFIRMED_SENT', 'CONFIRMED_NOT_SENT')),
  CONSTRAINT "AccountMailDeliveryReconciliation_evidence_source_check"
    CHECK ("evidenceSource" IN ('PROVIDER_CONSOLE', 'PROVIDER_SUPPORT', 'MAIL_LOG', 'RECIPIENT_CONFIRMATION', 'OTHER')),
  CONSTRAINT "AccountMailDeliveryReconciliation_prior_state_check"
    CHECK (
      "priorFailureClass" = 'INDETERMINATE'
      AND "priorErrorCode" ~ '^[A-Z][A-Z0-9_]*$'
    ),
  CONSTRAINT "AccountMailDeliveryReconciliation_action_check"
    CHECK (
      (
        "decision" = 'CONFIRMED_SENT'
        AND "resolutionAction" = 'DELIVERY_CONFIRMED_SENT'
        AND "successorDeliveryId" IS NULL
      )
      OR (
        "decision" = 'CONFIRMED_NOT_SENT'
        AND "purpose" = 'EMAIL_VERIFICATION'
        AND "resolutionAction" = 'VERIFICATION_REPLACED'
        AND "successorDeliveryId" IS NOT NULL
        AND "successorDeliveryId" <> "deliveryId"
      )
      OR (
        "decision" = 'CONFIRMED_NOT_SENT'
        AND "purpose" = 'PASSWORD_RESET'
        AND "resolutionAction" = 'PASSWORD_RESET_REINITIATION_REQUIRED'
        AND "successorDeliveryId" IS NULL
      )
    ),
  CONSTRAINT "AccountMailDeliveryReconciliation_text_check" CHECK (
    CHAR_LENGTH(BTRIM("evidenceReference")) BETWEEN 1 AND 500
    AND CHAR_LENGTH(BTRIM("reason")) BETWEEN 1 AND 500
    AND CHAR_LENGTH(BTRIM("requestId")) BETWEEN 1 AND 200
  )
);

CREATE INDEX "AccountMailDeliveryReconciliation_account_resolved_idx"
  ON "AccountMailDeliveryReconciliation"("accountId", "resolvedAt" DESC, "deliveryId");

INSERT INTO "Permission" (
  "id", "code", "name", "module", "description", "createdAt", "updatedAt"
) VALUES (
  'permission-account-mail-reconciliation-manage',
  'account.mail.reconciliation.manage',
  '裁决未知邮件投递结果',
  'USER',
  '基于外部证据一次性裁决未知的账号邮件投递结果，不允许直接重试旧投递',
  CURRENT_TIMESTAMP,
  CURRENT_TIMESTAMP
);

INSERT INTO "RolePermission" ("id", "roleId", "permissionId", "createdAt")
SELECT
  'rp-admin-account-mail-reconciliation-manage',
  role."id",
  permission."id",
  CURRENT_TIMESTAMP
FROM "RoleDefinition" role
JOIN "Permission" permission ON permission."code" = 'account.mail.reconciliation.manage'
WHERE role."id" = 'role-admin'
ON CONFLICT ("roleId", "permissionId") DO NOTHING;

INSERT INTO "RoleTemplatePermission" (
  "id", "roleTemplateId", "permissionId", "createdAt"
)
SELECT
  'rtp-' || LOWER(template."code") || '-account-mail-reconciliation-manage',
  template."id",
  permission."id",
  CURRENT_TIMESTAMP
FROM "RoleTemplate" template
JOIN "Permission" permission ON permission."code" = 'account.mail.reconciliation.manage'
WHERE template."id" IN ('role-template-administrator', 'role-template-support')
ON CONFLICT ("roleTemplateId", "permissionId") DO NOTHING;
