-- CreateSchema
CREATE SCHEMA IF NOT EXISTS "public";

-- CreateEnum
CREATE TYPE "UserRole" AS ENUM ('GUEST', 'USER', 'TESTER', 'PREMIUM', 'MODERATOR', 'ADMIN');

-- CreateEnum
CREATE TYPE "UserStatus" AS ENUM ('ACTIVE', 'DISABLED', 'BANNED', 'PENDING_VERIFICATION');

-- CreateEnum
CREATE TYPE "RegisterSource" AS ENUM ('LOCAL', 'GUEST', 'GOOGLE', 'GITHUB', 'APPLE', 'ADMIN_CREATED');

-- CreateEnum
CREATE TYPE "AuthProvider" AS ENUM ('LOCAL', 'EMAIL_OTP', 'GOOGLE', 'GITHUB', 'APPLE', 'GUEST');

-- CreateEnum
CREATE TYPE "AuthSessionStatus" AS ENUM ('ACTIVE', 'REVOKED', 'EXPIRED', 'RISK_BLOCKED');

-- CreateEnum
CREATE TYPE "PermissionModule" AS ENUM ('AUTH', 'USER', 'GAME', 'WORLD', 'MODERATION', 'OPS', 'SYSTEM');

-- CreateEnum
CREATE TYPE "FeatureCategory" AS ENUM ('GAMEPLAY', 'ACCOUNT', 'CONTENT', 'ADMIN', 'OPS', 'EXPERIMENT');

-- CreateEnum
CREATE TYPE "AssignmentSource" AS ENUM ('SYSTEM', 'ADMIN', 'PLAN', 'SELF_SERVICE');

-- CreateEnum
CREATE TYPE "AssetVisibility" AS ENUM ('PRIVATE', 'TEAM', 'PUBLIC');

-- CreateEnum
CREATE TYPE "SaveExportStatus" AS ENUM ('QUEUED', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'CANCELED');

-- CreateEnum
CREATE TYPE "AdminMenuType" AS ENUM ('GROUP', 'PAGE', 'ACTION');

-- CreateEnum
CREATE TYPE "WorldTemplateType" AS ENUM ('PRESET', 'CUSTOM');

-- CreateEnum
CREATE TYPE "WorldVisibility" AS ENUM ('PRIVATE', 'UNLISTED', 'PUBLIC', 'OFFICIAL');

-- CreateEnum
CREATE TYPE "ModerationStatus" AS ENUM ('PENDING', 'APPROVED', 'REJECTED', 'FLAGGED');

-- CreateEnum
CREATE TYPE "CharacterStatus" AS ENUM ('ACTIVE', 'ARCHIVED');

-- CreateEnum
CREATE TYPE "SessionStatus" AS ENUM ('DRAFT', 'ACTIVE', 'FINISHED', 'ABANDONED', 'ARCHIVED');

-- CreateEnum
CREATE TYPE "TurnActionType" AS ENUM ('OPENING', 'OPTION', 'FREE_TEXT', 'ENDING', 'SYSTEM');

-- CreateEnum
CREATE TYPE "LlmRequestStatus" AS ENUM ('SUCCESS', 'FAILED', 'TIMEOUT', 'PARSE_ERROR', 'RATE_LIMITED');

-- CreateEnum
CREATE TYPE "UploadStatus" AS ENUM ('UPLOADED', 'QUEUED', 'PARSING', 'PARSED', 'FAILED');

-- CreateEnum
CREATE TYPE "ModerationTargetType" AS ENUM ('USER', 'WORLD_TEMPLATE', 'CUSTOM_WORLD_UPLOAD', 'GAME_SESSION', 'GAME_TURN');

-- CreateEnum
CREATE TYPE "ModerationCaseStatus" AS ENUM ('OPEN', 'REVIEWING', 'RESOLVED', 'REJECTED');

-- CreateEnum
CREATE TYPE "DeploymentEnvironment" AS ENUM ('LOCAL', 'DEV', 'STAGING', 'PROD');

-- CreateEnum
CREATE TYPE "DeployType" AS ENUM ('DOCKER_COMPOSE', 'JENKINS', 'MANUAL', 'SCRIPT');

-- CreateEnum
CREATE TYPE "PipelineTriggerType" AS ENUM ('MANUAL', 'GIT_PUSH', 'WEBHOOK', 'SCHEDULED', 'ROLLBACK');

-- CreateEnum
CREATE TYPE "PipelineRunStatus" AS ENUM ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELED');

-- CreateEnum
CREATE TYPE "DeploymentStatus" AS ENUM ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'ROLLED_BACK', 'CANCELED');

-- CreateTable
CREATE TABLE "User" (
    "id" TEXT NOT NULL,
    "email" TEXT,
    "phone" TEXT,
    "nickname" TEXT NOT NULL,
    "passwordHash" TEXT,
    "role" "UserRole" NOT NULL DEFAULT 'USER',
    "status" "UserStatus" NOT NULL DEFAULT 'ACTIVE',
    "registerSource" "RegisterSource" NOT NULL DEFAULT 'LOCAL',
    "emailVerifiedAt" TIMESTAMP(3),
    "bannedReason" TEXT,
    "lastLoginAt" TIMESTAMP(3),
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "User_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "PlayerProfile" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "displayName" TEXT NOT NULL,
    "avatarUrl" TEXT,
    "preferencesJson" JSONB,
    "locale" TEXT DEFAULT 'zh-CN',
    "timezone" TEXT DEFAULT 'Asia/Shanghai',
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "PlayerProfile_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "UserAuthProvider" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "provider" "AuthProvider" NOT NULL,
    "providerUserId" TEXT NOT NULL,
    "providerMetaJson" JSONB,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "UserAuthProvider_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "AuthSession" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "sessionTokenHash" TEXT NOT NULL,
    "refreshTokenHash" TEXT NOT NULL,
    "deviceInfo" JSONB,
    "ipAddress" TEXT,
    "userAgent" TEXT,
    "status" "AuthSessionStatus" NOT NULL DEFAULT 'ACTIVE',
    "expiresAt" TIMESTAMP(3) NOT NULL,
    "lastActiveAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "AuthSession_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "Permission" (
    "id" TEXT NOT NULL,
    "code" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "module" "PermissionModule" NOT NULL,
    "description" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "Permission_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "RoleDefinition" (
    "id" TEXT NOT NULL,
    "code" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "description" TEXT,
    "isSystem" BOOLEAN NOT NULL DEFAULT true,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "RoleDefinition_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "RolePermission" (
    "id" TEXT NOT NULL,
    "roleId" TEXT NOT NULL,
    "permissionId" TEXT NOT NULL,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "RolePermission_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "UserRoleAssignment" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "roleId" TEXT NOT NULL,
    "assignedById" TEXT,
    "assignmentSource" "AssignmentSource" NOT NULL DEFAULT 'SYSTEM',
    "assignedAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "UserRoleAssignment_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "FeatureFlag" (
    "id" TEXT NOT NULL,
    "code" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "description" TEXT,
    "category" "FeatureCategory" NOT NULL,
    "defaultEnabled" BOOLEAN NOT NULL DEFAULT false,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "FeatureFlag_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "UserFeatureAssignment" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "featureId" TEXT NOT NULL,
    "enabled" BOOLEAN NOT NULL,
    "assignedById" TEXT,
    "assignmentSource" "AssignmentSource" NOT NULL DEFAULT 'SYSTEM',
    "assignedAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "UserFeatureAssignment_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "QuotaPlan" (
    "id" TEXT NOT NULL,
    "code" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "description" TEXT,
    "dailyTurnLimit" INTEGER NOT NULL,
    "dailyTokenLimit" INTEGER NOT NULL,
    "maxCharacterCount" INTEGER NOT NULL,
    "maxActiveSessionCount" INTEGER NOT NULL,
    "canUploadCustomWorld" BOOLEAN NOT NULL DEFAULT false,
    "canUsePremiumModels" BOOLEAN NOT NULL DEFAULT false,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "QuotaPlan_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "QuotaPlanAssignment" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "quotaPlanId" TEXT NOT NULL,
    "assignedById" TEXT,
    "assignmentSource" "AssignmentSource" NOT NULL DEFAULT 'SYSTEM',
    "effectiveFrom" TIMESTAMP(3) NOT NULL,
    "effectiveTo" TIMESTAMP(3),
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "QuotaPlanAssignment_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "AdminMenu" (
    "id" TEXT NOT NULL,
    "code" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "path" TEXT,
    "icon" TEXT,
    "parentId" TEXT,
    "menuType" "AdminMenuType" NOT NULL DEFAULT 'PAGE',
    "sortNo" INTEGER NOT NULL DEFAULT 0,
    "requiredPermissionCode" TEXT,
    "isVisible" BOOLEAN NOT NULL DEFAULT true,
    "createdById" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "AdminMenu_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "AssetObject" (
    "id" TEXT NOT NULL,
    "ownerUserId" TEXT,
    "bucket" TEXT NOT NULL,
    "objectKey" TEXT NOT NULL,
    "originalFileName" TEXT,
    "mimeType" TEXT,
    "sizeBytes" INTEGER,
    "visibility" "AssetVisibility" NOT NULL DEFAULT 'PRIVATE',
    "checksum" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "AssetObject_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "SaveExportJob" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "sessionId" TEXT NOT NULL,
    "status" "SaveExportStatus" NOT NULL DEFAULT 'QUEUED',
    "exportFileId" TEXT,
    "operatorUserId" TEXT,
    "failureReason" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "SaveExportJob_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "UserQuota" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "planCode" TEXT NOT NULL,
    "dailyTurnLimit" INTEGER NOT NULL,
    "dailyTokenLimit" INTEGER NOT NULL,
    "maxCharacterCount" INTEGER NOT NULL,
    "maxActiveSessionCount" INTEGER NOT NULL,
    "canUploadCustomWorld" BOOLEAN NOT NULL DEFAULT false,
    "canUsePremiumModels" BOOLEAN NOT NULL DEFAULT false,
    "effectiveFrom" TIMESTAMP(3) NOT NULL,
    "effectiveTo" TIMESTAMP(3),
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "UserQuota_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "UserUsageDaily" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "usageDate" TIMESTAMP(3) NOT NULL,
    "turnCount" INTEGER NOT NULL DEFAULT 0,
    "promptTokens" INTEGER NOT NULL DEFAULT 0,
    "completionTokens" INTEGER NOT NULL DEFAULT 0,
    "imageUploadCount" INTEGER NOT NULL DEFAULT 0,
    "customWorldParseCount" INTEGER NOT NULL DEFAULT 0,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "UserUsageDaily_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "WorldTemplate" (
    "id" TEXT NOT NULL,
    "type" "WorldTemplateType" NOT NULL,
    "name" TEXT NOT NULL,
    "theme" TEXT NOT NULL,
    "sourceText" TEXT,
    "configJson" JSONB NOT NULL,
    "createdById" TEXT,
    "status" TEXT NOT NULL DEFAULT 'ACTIVE',
    "visibility" "WorldVisibility" NOT NULL DEFAULT 'PRIVATE',
    "versionNo" INTEGER NOT NULL DEFAULT 1,
    "moderationStatus" "ModerationStatus" NOT NULL DEFAULT 'PENDING',
    "publishedAt" TIMESTAMP(3),
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "WorldTemplate_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "Character" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "worldTemplateId" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "className" TEXT NOT NULL,
    "bio" TEXT,
    "age" TEXT,
    "gender" TEXT,
    "personality" TEXT,
    "origin" TEXT,
    "attributesJson" JSONB NOT NULL,
    "talentsJson" JSONB NOT NULL,
    "worldSnapshotJson" JSONB,
    "status" "CharacterStatus" NOT NULL DEFAULT 'ACTIVE',
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "Character_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "GameSession" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "characterId" TEXT NOT NULL,
    "worldTemplateId" TEXT NOT NULL,
    "status" "SessionStatus" NOT NULL DEFAULT 'DRAFT',
    "roundCount" INTEGER NOT NULL DEFAULT 0,
    "currentAttributesJson" JSONB NOT NULL,
    "pendingOptionsJson" JSONB,
    "pendingEvent" TEXT,
    "finalTitle" TEXT,
    "finalComment" TEXT,
    "lastCheckpointTurnNo" INTEGER NOT NULL DEFAULT 0,
    "sessionSummary" TEXT,
    "llmProvider" TEXT,
    "llmModelName" TEXT,
    "startedAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "endedAt" TIMESTAMP(3),
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "GameSession_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "GameTurn" (
    "id" TEXT NOT NULL,
    "sessionId" TEXT NOT NULL,
    "turnNo" INTEGER NOT NULL,
    "userActionType" "TurnActionType" NOT NULL,
    "userActionText" TEXT,
    "storyText" TEXT NOT NULL,
    "randomEventJson" JSONB,
    "scoreChangesJson" JSONB,
    "breakthroughFlagsJson" JSONB,
    "optionsJson" JSONB,
    "attributesBeforeJson" JSONB,
    "attributesAfterJson" JSONB,
    "requestTraceId" TEXT,
    "rawLlmResponseJson" JSONB,
    "promptVersion" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "GameTurn_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "LlmRequestLog" (
    "id" TEXT NOT NULL,
    "sessionId" TEXT NOT NULL,
    "turnId" TEXT,
    "provider" TEXT NOT NULL,
    "modelName" TEXT NOT NULL,
    "requestPayloadJson" JSONB,
    "responsePayloadJson" JSONB,
    "promptTokens" INTEGER,
    "completionTokens" INTEGER,
    "latencyMs" INTEGER,
    "status" "LlmRequestStatus" NOT NULL,
    "errorMessage" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "LlmRequestLog_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "CustomWorldUpload" (
    "id" TEXT NOT NULL,
    "userId" TEXT NOT NULL,
    "sourceFileUrl" TEXT,
    "sourceText" TEXT,
    "parsedWorldJson" JSONB,
    "status" "UploadStatus" NOT NULL DEFAULT 'UPLOADED',
    "moderationStatus" "ModerationStatus" NOT NULL DEFAULT 'PENDING',
    "failureReason" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "CustomWorldUpload_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "ModerationCase" (
    "id" TEXT NOT NULL,
    "userId" TEXT,
    "targetType" "ModerationTargetType" NOT NULL,
    "targetId" TEXT NOT NULL,
    "reasonCode" TEXT NOT NULL,
    "status" "ModerationCaseStatus" NOT NULL DEFAULT 'OPEN',
    "reviewerId" TEXT,
    "reviewNote" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "ModerationCase_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "AuditLog" (
    "id" TEXT NOT NULL,
    "operatorUserId" TEXT,
    "action" TEXT NOT NULL,
    "targetType" TEXT NOT NULL,
    "targetId" TEXT,
    "requestId" TEXT,
    "detailJson" JSONB,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT "AuditLog_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "DeploymentTarget" (
    "id" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "environment" "DeploymentEnvironment" NOT NULL,
    "baseUrl" TEXT,
    "deployType" "DeployType" NOT NULL,
    "isActive" BOOLEAN NOT NULL DEFAULT true,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "DeploymentTarget_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "PipelineRun" (
    "id" TEXT NOT NULL,
    "pipelineName" TEXT NOT NULL,
    "triggerType" "PipelineTriggerType" NOT NULL,
    "triggeredById" TEXT,
    "gitBranch" TEXT,
    "gitCommitSha" TEXT,
    "gitCommitMessage" TEXT,
    "status" "PipelineRunStatus" NOT NULL DEFAULT 'QUEUED',
    "startedAt" TIMESTAMP(3),
    "finishedAt" TIMESTAMP(3),
    "durationMs" INTEGER,
    "buildLogUrl" TEXT,
    "rawPayloadJson" JSONB,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "PipelineRun_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "ReleaseVersion" (
    "id" TEXT NOT NULL,
    "versionCode" TEXT NOT NULL,
    "gitCommitSha" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "releaseNote" TEXT,
    "createdById" TEXT,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "ReleaseVersion_pkey" PRIMARY KEY ("id")
);

-- CreateTable
CREATE TABLE "DeploymentRecord" (
    "id" TEXT NOT NULL,
    "releaseVersionId" TEXT NOT NULL,
    "pipelineRunId" TEXT,
    "deploymentTargetId" TEXT NOT NULL,
    "status" "DeploymentStatus" NOT NULL DEFAULT 'PENDING',
    "startedAt" TIMESTAMP(3),
    "finishedAt" TIMESTAMP(3),
    "durationMs" INTEGER,
    "rollbackOfId" TEXT,
    "detailJson" JSONB,
    "createdAt" TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updatedAt" TIMESTAMP(3) NOT NULL,

    CONSTRAINT "DeploymentRecord_pkey" PRIMARY KEY ("id")
);

-- CreateIndex
CREATE UNIQUE INDEX "User_email_key" ON "User"("email");

-- CreateIndex
CREATE UNIQUE INDEX "User_phone_key" ON "User"("phone");

-- CreateIndex
CREATE INDEX "User_role_status_idx" ON "User"("role", "status");

-- CreateIndex
CREATE INDEX "User_createdAt_idx" ON "User"("createdAt");

-- CreateIndex
CREATE UNIQUE INDEX "PlayerProfile_userId_key" ON "PlayerProfile"("userId");

-- CreateIndex
CREATE INDEX "UserAuthProvider_userId_provider_idx" ON "UserAuthProvider"("userId", "provider");

-- CreateIndex
CREATE UNIQUE INDEX "UserAuthProvider_provider_providerUserId_key" ON "UserAuthProvider"("provider", "providerUserId");

-- CreateIndex
CREATE INDEX "AuthSession_userId_status_expiresAt_idx" ON "AuthSession"("userId", "status", "expiresAt");

-- CreateIndex
CREATE UNIQUE INDEX "AuthSession_sessionTokenHash_key" ON "AuthSession"("sessionTokenHash");

-- CreateIndex
CREATE UNIQUE INDEX "AuthSession_refreshTokenHash_key" ON "AuthSession"("refreshTokenHash");

-- CreateIndex
CREATE UNIQUE INDEX "Permission_code_key" ON "Permission"("code");

-- CreateIndex
CREATE INDEX "Permission_module_createdAt_idx" ON "Permission"("module", "createdAt");

-- CreateIndex
CREATE UNIQUE INDEX "RoleDefinition_code_key" ON "RoleDefinition"("code");

-- CreateIndex
CREATE INDEX "RolePermission_permissionId_idx" ON "RolePermission"("permissionId");

-- CreateIndex
CREATE UNIQUE INDEX "RolePermission_roleId_permissionId_key" ON "RolePermission"("roleId", "permissionId");

-- CreateIndex
CREATE INDEX "UserRoleAssignment_roleId_idx" ON "UserRoleAssignment"("roleId");

-- CreateIndex
CREATE INDEX "UserRoleAssignment_assignedById_idx" ON "UserRoleAssignment"("assignedById");

-- CreateIndex
CREATE UNIQUE INDEX "UserRoleAssignment_userId_roleId_key" ON "UserRoleAssignment"("userId", "roleId");

-- CreateIndex
CREATE UNIQUE INDEX "FeatureFlag_code_key" ON "FeatureFlag"("code");

-- CreateIndex
CREATE INDEX "FeatureFlag_category_defaultEnabled_idx" ON "FeatureFlag"("category", "defaultEnabled");

-- CreateIndex
CREATE INDEX "UserFeatureAssignment_featureId_idx" ON "UserFeatureAssignment"("featureId");

-- CreateIndex
CREATE INDEX "UserFeatureAssignment_assignedById_idx" ON "UserFeatureAssignment"("assignedById");

-- CreateIndex
CREATE UNIQUE INDEX "UserFeatureAssignment_userId_featureId_key" ON "UserFeatureAssignment"("userId", "featureId");

-- CreateIndex
CREATE UNIQUE INDEX "QuotaPlan_code_key" ON "QuotaPlan"("code");

-- CreateIndex
CREATE INDEX "QuotaPlanAssignment_userId_effectiveFrom_effectiveTo_idx" ON "QuotaPlanAssignment"("userId", "effectiveFrom", "effectiveTo");

-- CreateIndex
CREATE INDEX "QuotaPlanAssignment_quotaPlanId_idx" ON "QuotaPlanAssignment"("quotaPlanId");

-- CreateIndex
CREATE INDEX "QuotaPlanAssignment_assignedById_idx" ON "QuotaPlanAssignment"("assignedById");

-- CreateIndex
CREATE UNIQUE INDEX "AdminMenu_code_key" ON "AdminMenu"("code");

-- CreateIndex
CREATE INDEX "AdminMenu_parentId_sortNo_idx" ON "AdminMenu"("parentId", "sortNo");

-- CreateIndex
CREATE INDEX "AdminMenu_requiredPermissionCode_idx" ON "AdminMenu"("requiredPermissionCode");

-- CreateIndex
CREATE INDEX "AssetObject_ownerUserId_createdAt_idx" ON "AssetObject"("ownerUserId", "createdAt");

-- CreateIndex
CREATE UNIQUE INDEX "AssetObject_bucket_objectKey_key" ON "AssetObject"("bucket", "objectKey");

-- CreateIndex
CREATE INDEX "SaveExportJob_userId_status_createdAt_idx" ON "SaveExportJob"("userId", "status", "createdAt");

-- CreateIndex
CREATE INDEX "SaveExportJob_sessionId_idx" ON "SaveExportJob"("sessionId");

-- CreateIndex
CREATE INDEX "SaveExportJob_exportFileId_idx" ON "SaveExportJob"("exportFileId");

-- CreateIndex
CREATE INDEX "SaveExportJob_operatorUserId_idx" ON "SaveExportJob"("operatorUserId");

-- CreateIndex
CREATE INDEX "UserQuota_userId_effectiveFrom_effectiveTo_idx" ON "UserQuota"("userId", "effectiveFrom", "effectiveTo");

-- CreateIndex
CREATE INDEX "UserUsageDaily_usageDate_idx" ON "UserUsageDaily"("usageDate");

-- CreateIndex
CREATE UNIQUE INDEX "UserUsageDaily_userId_usageDate_key" ON "UserUsageDaily"("userId", "usageDate");

-- CreateIndex
CREATE INDEX "WorldTemplate_type_visibility_moderationStatus_idx" ON "WorldTemplate"("type", "visibility", "moderationStatus");

-- CreateIndex
CREATE INDEX "WorldTemplate_createdById_idx" ON "WorldTemplate"("createdById");

-- CreateIndex
CREATE INDEX "Character_userId_status_idx" ON "Character"("userId", "status");

-- CreateIndex
CREATE INDEX "Character_worldTemplateId_idx" ON "Character"("worldTemplateId");

-- CreateIndex
CREATE INDEX "GameSession_userId_status_updatedAt_idx" ON "GameSession"("userId", "status", "updatedAt");

-- CreateIndex
CREATE INDEX "GameSession_characterId_idx" ON "GameSession"("characterId");

-- CreateIndex
CREATE INDEX "GameSession_worldTemplateId_idx" ON "GameSession"("worldTemplateId");

-- CreateIndex
CREATE INDEX "GameTurn_sessionId_createdAt_idx" ON "GameTurn"("sessionId", "createdAt");

-- CreateIndex
CREATE INDEX "GameTurn_requestTraceId_idx" ON "GameTurn"("requestTraceId");

-- CreateIndex
CREATE UNIQUE INDEX "GameTurn_sessionId_turnNo_key" ON "GameTurn"("sessionId", "turnNo");

-- CreateIndex
CREATE INDEX "LlmRequestLog_sessionId_createdAt_idx" ON "LlmRequestLog"("sessionId", "createdAt");

-- CreateIndex
CREATE INDEX "LlmRequestLog_turnId_idx" ON "LlmRequestLog"("turnId");

-- CreateIndex
CREATE INDEX "LlmRequestLog_provider_modelName_idx" ON "LlmRequestLog"("provider", "modelName");

-- CreateIndex
CREATE INDEX "CustomWorldUpload_userId_status_createdAt_idx" ON "CustomWorldUpload"("userId", "status", "createdAt");

-- CreateIndex
CREATE INDEX "ModerationCase_targetType_targetId_idx" ON "ModerationCase"("targetType", "targetId");

-- CreateIndex
CREATE INDEX "ModerationCase_status_createdAt_idx" ON "ModerationCase"("status", "createdAt");

-- CreateIndex
CREATE INDEX "AuditLog_operatorUserId_createdAt_idx" ON "AuditLog"("operatorUserId", "createdAt");

-- CreateIndex
CREATE INDEX "AuditLog_targetType_targetId_idx" ON "AuditLog"("targetType", "targetId");

-- CreateIndex
CREATE INDEX "AuditLog_requestId_idx" ON "AuditLog"("requestId");

-- CreateIndex
CREATE INDEX "DeploymentTarget_environment_isActive_idx" ON "DeploymentTarget"("environment", "isActive");

-- CreateIndex
CREATE UNIQUE INDEX "DeploymentTarget_name_environment_key" ON "DeploymentTarget"("name", "environment");

-- CreateIndex
CREATE INDEX "PipelineRun_pipelineName_createdAt_idx" ON "PipelineRun"("pipelineName", "createdAt");

-- CreateIndex
CREATE INDEX "PipelineRun_status_createdAt_idx" ON "PipelineRun"("status", "createdAt");

-- CreateIndex
CREATE INDEX "PipelineRun_gitBranch_gitCommitSha_idx" ON "PipelineRun"("gitBranch", "gitCommitSha");

-- CreateIndex
CREATE UNIQUE INDEX "ReleaseVersion_versionCode_key" ON "ReleaseVersion"("versionCode");

-- CreateIndex
CREATE INDEX "ReleaseVersion_gitCommitSha_idx" ON "ReleaseVersion"("gitCommitSha");

-- CreateIndex
CREATE INDEX "ReleaseVersion_createdAt_idx" ON "ReleaseVersion"("createdAt");

-- CreateIndex
CREATE INDEX "DeploymentRecord_releaseVersionId_createdAt_idx" ON "DeploymentRecord"("releaseVersionId", "createdAt");

-- CreateIndex
CREATE INDEX "DeploymentRecord_deploymentTargetId_status_idx" ON "DeploymentRecord"("deploymentTargetId", "status");

-- CreateIndex
CREATE INDEX "DeploymentRecord_pipelineRunId_idx" ON "DeploymentRecord"("pipelineRunId");

-- CreateIndex
CREATE INDEX "DeploymentRecord_rollbackOfId_idx" ON "DeploymentRecord"("rollbackOfId");

-- AddForeignKey
ALTER TABLE "PlayerProfile" ADD CONSTRAINT "PlayerProfile_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "UserAuthProvider" ADD CONSTRAINT "UserAuthProvider_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "AuthSession" ADD CONSTRAINT "AuthSession_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "RolePermission" ADD CONSTRAINT "RolePermission_roleId_fkey" FOREIGN KEY ("roleId") REFERENCES "RoleDefinition"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "RolePermission" ADD CONSTRAINT "RolePermission_permissionId_fkey" FOREIGN KEY ("permissionId") REFERENCES "Permission"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "UserRoleAssignment" ADD CONSTRAINT "UserRoleAssignment_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "UserRoleAssignment" ADD CONSTRAINT "UserRoleAssignment_roleId_fkey" FOREIGN KEY ("roleId") REFERENCES "RoleDefinition"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "UserRoleAssignment" ADD CONSTRAINT "UserRoleAssignment_assignedById_fkey" FOREIGN KEY ("assignedById") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "UserFeatureAssignment" ADD CONSTRAINT "UserFeatureAssignment_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "UserFeatureAssignment" ADD CONSTRAINT "UserFeatureAssignment_featureId_fkey" FOREIGN KEY ("featureId") REFERENCES "FeatureFlag"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "UserFeatureAssignment" ADD CONSTRAINT "UserFeatureAssignment_assignedById_fkey" FOREIGN KEY ("assignedById") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "QuotaPlanAssignment" ADD CONSTRAINT "QuotaPlanAssignment_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "QuotaPlanAssignment" ADD CONSTRAINT "QuotaPlanAssignment_quotaPlanId_fkey" FOREIGN KEY ("quotaPlanId") REFERENCES "QuotaPlan"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "QuotaPlanAssignment" ADD CONSTRAINT "QuotaPlanAssignment_assignedById_fkey" FOREIGN KEY ("assignedById") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "AdminMenu" ADD CONSTRAINT "AdminMenu_parentId_fkey" FOREIGN KEY ("parentId") REFERENCES "AdminMenu"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "AdminMenu" ADD CONSTRAINT "AdminMenu_createdById_fkey" FOREIGN KEY ("createdById") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "AssetObject" ADD CONSTRAINT "AssetObject_ownerUserId_fkey" FOREIGN KEY ("ownerUserId") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "SaveExportJob" ADD CONSTRAINT "SaveExportJob_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "SaveExportJob" ADD CONSTRAINT "SaveExportJob_sessionId_fkey" FOREIGN KEY ("sessionId") REFERENCES "GameSession"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "SaveExportJob" ADD CONSTRAINT "SaveExportJob_exportFileId_fkey" FOREIGN KEY ("exportFileId") REFERENCES "AssetObject"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "SaveExportJob" ADD CONSTRAINT "SaveExportJob_operatorUserId_fkey" FOREIGN KEY ("operatorUserId") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "UserQuota" ADD CONSTRAINT "UserQuota_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "UserUsageDaily" ADD CONSTRAINT "UserUsageDaily_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "WorldTemplate" ADD CONSTRAINT "WorldTemplate_createdById_fkey" FOREIGN KEY ("createdById") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "Character" ADD CONSTRAINT "Character_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "Character" ADD CONSTRAINT "Character_worldTemplateId_fkey" FOREIGN KEY ("worldTemplateId") REFERENCES "WorldTemplate"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "GameSession" ADD CONSTRAINT "GameSession_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "GameSession" ADD CONSTRAINT "GameSession_characterId_fkey" FOREIGN KEY ("characterId") REFERENCES "Character"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "GameSession" ADD CONSTRAINT "GameSession_worldTemplateId_fkey" FOREIGN KEY ("worldTemplateId") REFERENCES "WorldTemplate"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "GameTurn" ADD CONSTRAINT "GameTurn_sessionId_fkey" FOREIGN KEY ("sessionId") REFERENCES "GameSession"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "LlmRequestLog" ADD CONSTRAINT "LlmRequestLog_sessionId_fkey" FOREIGN KEY ("sessionId") REFERENCES "GameSession"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "LlmRequestLog" ADD CONSTRAINT "LlmRequestLog_turnId_fkey" FOREIGN KEY ("turnId") REFERENCES "GameTurn"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "CustomWorldUpload" ADD CONSTRAINT "CustomWorldUpload_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ModerationCase" ADD CONSTRAINT "ModerationCase_userId_fkey" FOREIGN KEY ("userId") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ModerationCase" ADD CONSTRAINT "ModerationCase_reviewerId_fkey" FOREIGN KEY ("reviewerId") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "AuditLog" ADD CONSTRAINT "AuditLog_operatorUserId_fkey" FOREIGN KEY ("operatorUserId") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "PipelineRun" ADD CONSTRAINT "PipelineRun_triggeredById_fkey" FOREIGN KEY ("triggeredById") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "ReleaseVersion" ADD CONSTRAINT "ReleaseVersion_createdById_fkey" FOREIGN KEY ("createdById") REFERENCES "User"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "DeploymentRecord" ADD CONSTRAINT "DeploymentRecord_releaseVersionId_fkey" FOREIGN KEY ("releaseVersionId") REFERENCES "ReleaseVersion"("id") ON DELETE CASCADE ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "DeploymentRecord" ADD CONSTRAINT "DeploymentRecord_pipelineRunId_fkey" FOREIGN KEY ("pipelineRunId") REFERENCES "PipelineRun"("id") ON DELETE SET NULL ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "DeploymentRecord" ADD CONSTRAINT "DeploymentRecord_deploymentTargetId_fkey" FOREIGN KEY ("deploymentTargetId") REFERENCES "DeploymentTarget"("id") ON DELETE RESTRICT ON UPDATE CASCADE;

-- AddForeignKey
ALTER TABLE "DeploymentRecord" ADD CONSTRAINT "DeploymentRecord_rollbackOfId_fkey" FOREIGN KEY ("rollbackOfId") REFERENCES "DeploymentRecord"("id") ON DELETE SET NULL ON UPDATE CASCADE;

