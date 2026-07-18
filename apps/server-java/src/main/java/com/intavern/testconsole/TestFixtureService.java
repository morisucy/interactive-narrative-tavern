package com.intavern.testconsole;

import com.intavern.account.AccountProvisioningService;
import com.intavern.account.AccountProvisioningService.FixtureAccountResult;
import com.intavern.account.AccountProvisioningSpec;
import com.intavern.config.LocalFixtureProperties;
import com.intavern.reference.ConfigurationKind;
import com.intavern.reference.ConfigurationLifecycle;
import com.intavern.reference.ReferenceDataService;
import com.intavern.reference.persistence.ConfigurationRevisionRecord;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TestFixtureService {

  private final AccountProvisioningService provisioningService;
  private final LocalFixtureProperties properties;
  private final ReferenceDataService referenceDataService;

  public TestFixtureService(
    AccountProvisioningService provisioningService,
    LocalFixtureProperties properties,
    ReferenceDataService referenceDataService
  ) {
    this.provisioningService = provisioningService;
    this.properties = properties;
    this.referenceDataService = referenceDataService;
  }

  public FixtureResult applyM1Clean() {
    List<AccountProvisioningSpec> accounts = List.of(
      new AccountProvisioningSpec(
        "user-admin",
        "admin@example.com",
        "admin",
        properties.adminPassword(),
        "ADMIN",
        "ADMIN_FULL",
        AccountProvisioningService.allFeatures()
      ),
      new AccountProvisioningSpec(
        "user-tester",
        "tester@example.com",
        "tester",
        properties.testerPassword(),
        "TESTER",
        "TESTER_FULL",
        AccountProvisioningService.allFeatures()
      ),
      new AccountProvisioningSpec(
        "user-normal",
        "user@example.com",
        "user",
        properties.playerPassword(),
        "USER",
        "FREE",
        List.of("gameplay.core")
      )
    );
    int created = 0;
    for (AccountProvisioningSpec account : accounts) {
      FixtureAccountResult result = provisioningService.restoreFixtureAccount(account);
      if (result == FixtureAccountResult.CREATED) {
        created++;
      }
    }
    return new FixtureResult("M1_CLEAN", created, accounts.size() - created);
  }

  /** Activates the versioned M1 bundle through the same lifecycle service used by Admin. */
  @Transactional
  public FixtureResult applyM1Active() {
    activate(ConfigurationKind.WORLD_REVISION, "world-emberfall-r1");
    activate(ConfigurationKind.MODEL_PROFILE_REVISION, "model-profile-standard-local-r1");
    activate(ConfigurationKind.MODEL_PROFILE_REVISION, "model-profile-fast-local-r1");
    activate(ConfigurationKind.GENERATION_POLICY_RELEASE, "generation-policy-baseline-r1");
    activate(ConfigurationKind.QUOTA_PLAN_REVISION, "quota-free-r2");
    activate(ConfigurationKind.QUOTA_PLAN_REVISION, "quota-tester-full-r2");
    activate(ConfigurationKind.QUOTA_PLAN_REVISION, "quota-admin-full-r2");
    FixtureResult accounts = applyM1Clean();
    return new FixtureResult("M1_ACTIVE", accounts.createdAccounts(), accounts.restoredAccounts());
  }

  private void activate(ConfigurationKind kind, String revisionId) {
    ConfigurationRevisionRecord revision = find(kind, revisionId);
    if (revision.lifecycle() == ConfigurationLifecycle.DRAFT) {
      referenceDataService.validate(kind, revisionId, "user-admin", "test-fixture-m1-active");
      revision = find(kind, revisionId);
    }
    if (revision.lifecycle() == ConfigurationLifecycle.VALIDATED
      || revision.lifecycle() == ConfigurationLifecycle.RETIRED) {
      referenceDataService.activate(kind, revisionId, "user-admin", "test-fixture-m1-active");
    }
  }

  private ConfigurationRevisionRecord find(ConfigurationKind kind, String revisionId) {
    return referenceDataService.listRevisions().stream()
      .filter(candidate -> candidate.kind().equals(kind.name()) && candidate.id().equals(revisionId))
      .findFirst()
      .orElseThrow(() -> new IllegalStateException("M1 fixture revision is missing: " + revisionId));
  }

  public record FixtureResult(String fixtureCode, int createdAccounts, int restoredAccounts) {
  }
}
