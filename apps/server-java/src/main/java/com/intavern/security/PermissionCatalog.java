package com.intavern.security;

import java.util.Collections;
import java.util.SortedSet;
import java.util.TreeSet;

public final class PermissionCatalog {

  public static final String ACCOUNT_PROFILE_UPDATE = "account.profile.update";
  public static final String ACCOUNT_READ = "account.read";
  public static final String ACCOUNT_SUPPORT_MANAGE = "account.support.manage";
  public static final String ACCOUNT_MAIL_RECONCILIATION_MANAGE = "account.mail.reconciliation.manage";
  public static final String ACCESS_ROLE_ASSIGN = "access.role.assign";
  public static final String FEATURE_MANAGE = "feature.manage";
  public static final String AUTH_ME_READ = "auth.me.read";
  public static final String ADVENTURE_PLAY = "adventure.play";
  public static final String ADVENTURE_READ = "adventure.read";
  public static final String AUDIT_READ = "audit.read";
  public static final String QUOTA_USAGE_READ = "quota.usage.read";
  public static final String QUOTA_ADJUSTMENT_CREATE = "quota.adjustment.create";
  public static final String QUOTA_PLAN_READ = "quota.plan.read";
  public static final String QUOTA_PLAN_CREATE = "quota.plan.create";
  public static final String QUOTA_PLAN_VALIDATE = "quota.plan.validate";
  public static final String QUOTA_PLAN_ACTIVATE = "quota.plan.activate";
  public static final String QUOTA_PLAN_RETIRE = "quota.plan.retire";
  public static final String QUOTA_PLAN_REACTIVATE = "quota.plan.reactivate";
  public static final String QUOTA_ASSIGNMENT_READ = "quota.assignment.read";
  public static final String QUOTA_ASSIGNMENT_CREATE = "quota.assignment.create";
  public static final String QUOTA_ASSIGNMENT_MIGRATE = "quota.assignment.migrate";
  public static final String GENERATION_CONFIG_READ = "generation.config.read";
  public static final String MODEL_PROFILE_CREATE = "model-profile.create";
  public static final String MODEL_PROFILE_VALIDATE = "model-profile.validate";
  public static final String MODEL_PROFILE_ACTIVATE = "model-profile.activate";
  public static final String MODEL_PROFILE_RETIRE = "model-profile.retire";
  public static final String MODEL_PROFILE_REACTIVATE = "model-profile.reactivate";
  public static final String GENERATION_POLICY_CREATE = "generation-policy.create";
  public static final String GENERATION_POLICY_VALIDATE = "generation-policy.validate";
  public static final String GENERATION_POLICY_ACTIVATE = "generation-policy.activate";
  public static final String GENERATION_POLICY_RETIRE = "generation-policy.retire";
  public static final String GENERATION_POLICY_REACTIVATE = "generation-policy.reactivate";
  public static final String PROVIDER_ROUTE_READ = "provider-route.read";
  public static final String GENERATION_ATTEMPT_DIAGNOSTICS_READ = "generation.attempt.diagnostics.read";
  public static final String JOB_DIAGNOSTICS_READ = "job.diagnostics.read";
  public static final String REFERENCE_CONFIG_READ = "reference.config.read";
  public static final String REFERENCE_CONFIG_VALIDATE = "reference.config.validate";
  public static final String REFERENCE_CONFIG_ACTIVATE = "reference.config.activate";
  public static final String REFERENCE_CONFIG_RETIRE = "reference.config.retire";
  public static final String TEST_CONSOLE_READ = "test-console.read";
  public static final String TEST_CONSOLE_MANAGE = "test-console.manage";
  public static final String WORLD_PRIVATE_MANAGE = "world.private.manage";
  public static final String WORLD_REVIEW_MANAGE = "world.review.manage";
  public static final String WORLD_SAFETY_BLOCK = "world.safety.block";

  private static final SortedSet<String> CODES = Collections.unmodifiableSortedSet(new TreeSet<>(java.util.Set.of(
    ACCOUNT_PROFILE_UPDATE,
    ACCOUNT_READ,
    ACCOUNT_SUPPORT_MANAGE,
    ACCOUNT_MAIL_RECONCILIATION_MANAGE,
    ACCESS_ROLE_ASSIGN,
    FEATURE_MANAGE,
    AUTH_ME_READ,
    ADVENTURE_PLAY,
    ADVENTURE_READ,
    AUDIT_READ,
    QUOTA_USAGE_READ,
    QUOTA_ADJUSTMENT_CREATE,
    QUOTA_PLAN_READ,
    QUOTA_PLAN_CREATE,
    QUOTA_PLAN_VALIDATE,
    QUOTA_PLAN_ACTIVATE,
    QUOTA_PLAN_RETIRE,
    QUOTA_PLAN_REACTIVATE,
    QUOTA_ASSIGNMENT_READ,
    QUOTA_ASSIGNMENT_CREATE,
    QUOTA_ASSIGNMENT_MIGRATE,
    GENERATION_CONFIG_READ,
    MODEL_PROFILE_CREATE,
    MODEL_PROFILE_VALIDATE,
    MODEL_PROFILE_ACTIVATE,
    MODEL_PROFILE_RETIRE,
    MODEL_PROFILE_REACTIVATE,
    GENERATION_POLICY_CREATE,
    GENERATION_POLICY_VALIDATE,
    GENERATION_POLICY_ACTIVATE,
    GENERATION_POLICY_RETIRE,
    GENERATION_POLICY_REACTIVATE,
    PROVIDER_ROUTE_READ,
    GENERATION_ATTEMPT_DIAGNOSTICS_READ,
    JOB_DIAGNOSTICS_READ,
    REFERENCE_CONFIG_READ,
    REFERENCE_CONFIG_VALIDATE,
    REFERENCE_CONFIG_ACTIVATE,
    REFERENCE_CONFIG_RETIRE,
    TEST_CONSOLE_READ,
    TEST_CONSOLE_MANAGE,
    WORLD_PRIVATE_MANAGE,
    WORLD_REVIEW_MANAGE,
    WORLD_SAFETY_BLOCK
  )));

  private PermissionCatalog() {
  }

  public static SortedSet<String> codes() {
    return CODES;
  }
}
