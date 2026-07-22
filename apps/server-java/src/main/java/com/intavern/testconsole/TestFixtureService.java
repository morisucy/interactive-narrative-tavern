package com.intavern.testconsole;

import com.intavern.account.AccountProvisioningService;
import com.intavern.account.AccountProvisioningService.FixtureAccountResult;
import com.intavern.account.AccountProvisioningSpec;
import com.intavern.account.persistence.AccountProvisioningMapper;
import com.intavern.config.LocalFixtureProperties;
import com.intavern.reference.ConfigurationKind;
import com.intavern.reference.ConfigurationLifecycle;
import com.intavern.reference.ReferenceDataService;
import com.intavern.reference.persistence.ConfigurationRevisionRecord;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TestFixtureService {

  private final AccountProvisioningService provisioningService;
  private final AccountProvisioningMapper provisioningMapper;
  private final LocalFixtureProperties properties;
  private final ReferenceDataService referenceDataService;

  public TestFixtureService(
    AccountProvisioningService provisioningService,
    AccountProvisioningMapper provisioningMapper,
    LocalFixtureProperties properties,
    ReferenceDataService referenceDataService
  ) {
    this.provisioningService = provisioningService;
    this.provisioningMapper = provisioningMapper;
    this.properties = properties;
    this.referenceDataService = referenceDataService;
  }

  public FixtureResult applyM1Clean() {
    return restoreAccounts("M1_CLEAN", m1Accounts());
  }

  private List<AccountProvisioningSpec> m1Accounts() {
    return List.of(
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
  }

  private FixtureResult restoreAccounts(String fixtureCode, List<AccountProvisioningSpec> accounts) {
    int created = 0;
    for (AccountProvisioningSpec account : accounts) {
      FixtureAccountResult result = provisioningService.restoreFixtureAccount(account);
      if (result == FixtureAccountResult.CREATED) {
        created++;
      }
    }
    return new FixtureResult(fixtureCode, created, accounts.size() - created);
  }

  /** Activates the versioned M1 bundle through the same lifecycle service used by Admin. */
  @Transactional
  public FixtureResult applyM1Active() {
    List<AccountProvisioningSpec> accounts = m1Accounts();
    // A fresh database needs an Account row for lifecycle audit ownership. Its
    // temporary assignments are deliberately refreshed after all revisions activate.
    FixtureAccountResult operatorResult = provisioningService.restoreFixtureAccount(accounts.getFirst());
    String operatorAccountId = provisioningMapper.findIdByEmail("admin@example.com");
    if (operatorAccountId == null) {
      throw new IllegalStateException("M1 fixture administrator account is missing");
    }
    Map<String, ConfigurationRevisionRecord> latestOfficialWorlds = new TreeMap<>();
    referenceDataService.listRevisions().stream()
      .filter(revision -> revision.kind().equals(ConfigurationKind.WORLD_REVISION.name()))
      .filter(revision -> revision.id().startsWith("world-"))
      .forEach(revision -> latestOfficialWorlds.merge(
        revision.rootCode(),
        revision,
        (current, candidate) -> candidate.revisionNo() > current.revisionNo() ? candidate : current
      ));
    if (latestOfficialWorlds.isEmpty()) {
      throw new IllegalStateException("M1 fixture official World catalog is empty");
    }
    latestOfficialWorlds.values().forEach(revision ->
      activate(ConfigurationKind.WORLD_REVISION, revision.id(), operatorAccountId)
    );
    activate(ConfigurationKind.MODEL_PROFILE_REVISION, "model-profile-standard-local-r1", operatorAccountId);
    activate(ConfigurationKind.MODEL_PROFILE_REVISION, "model-profile-fast-local-r1", operatorAccountId);
    activate(ConfigurationKind.GENERATION_POLICY_RELEASE, "generation-policy-baseline-r1", operatorAccountId);
    activate(ConfigurationKind.QUOTA_PLAN_REVISION, "quota-free-r2", operatorAccountId);
    activate(ConfigurationKind.QUOTA_PLAN_REVISION, "quota-tester-full-r2", operatorAccountId);
    activate(ConfigurationKind.QUOTA_PLAN_REVISION, "quota-admin-full-r2", operatorAccountId);

    // Assignment SQL resolves the currently ACTIVE quota revision, so every
    // controlled Account must be restored only after the target bundle is active.
    int created = operatorResult == FixtureAccountResult.CREATED ? 1 : 0;
    provisioningService.restoreFixtureAccount(accounts.getFirst());
    for (int index = 1; index < accounts.size(); index++) {
      if (provisioningService.restoreFixtureAccount(accounts.get(index)) == FixtureAccountResult.CREATED) {
        created++;
      }
    }
    return new FixtureResult("M1_ACTIVE", created, accounts.size() - created);
  }

  private void activate(ConfigurationKind kind, String revisionId, String operatorAccountId) {
    ConfigurationRevisionRecord revision = find(kind, revisionId);
    if (revision.lifecycle() == ConfigurationLifecycle.DRAFT) {
      referenceDataService.validate(kind, revisionId, operatorAccountId, "test-fixture-m1-active");
      revision = find(kind, revisionId);
    }
    if (revision.lifecycle() == ConfigurationLifecycle.VALIDATED
      || revision.lifecycle() == ConfigurationLifecycle.RETIRED) {
      referenceDataService.activate(kind, revisionId, operatorAccountId, "test-fixture-m1-active");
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
