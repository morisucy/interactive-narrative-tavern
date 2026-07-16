package com.intavern.testconsole;

import com.intavern.account.AccountProvisioningService;
import com.intavern.account.AccountProvisioningService.FixtureAccountResult;
import com.intavern.account.AccountProvisioningSpec;
import com.intavern.config.LocalFixtureProperties;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class TestFixtureService {

  private final AccountProvisioningService provisioningService;
  private final LocalFixtureProperties properties;

  public TestFixtureService(
    AccountProvisioningService provisioningService,
    LocalFixtureProperties properties
  ) {
    this.provisioningService = provisioningService;
    this.properties = properties;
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

  public record FixtureResult(String fixtureCode, int createdAccounts, int restoredAccounts) {
  }
}
