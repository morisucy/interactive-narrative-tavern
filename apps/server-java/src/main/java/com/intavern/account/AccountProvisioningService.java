package com.intavern.account;

import com.intavern.account.persistence.AccountProvisioningInsert;
import com.intavern.account.persistence.AccountProvisioningMapper;
import com.intavern.security.PasswordHasher;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountProvisioningService {

  private final AccountProvisioningMapper mapper;
  private final PasswordHasher passwordHasher;
  private final Clock clock;

  public AccountProvisioningService(AccountProvisioningMapper mapper, PasswordHasher passwordHasher, Clock clock) {
    this.mapper = mapper;
    this.passwordHasher = passwordHasher;
    this.clock = clock;
  }

  @Transactional
  public boolean provisionActiveAccount(AccountProvisioningSpec account) {
    if (mapper.countByEmail(account.email()) > 0) {
      return false;
    }
    Instant now = clock.instant();
    AccountProvisioningInsert insert = new AccountProvisioningInsert(
      account.id(),
      account.email(),
      account.nickname(),
      passwordHasher.hash(account.password()),
      "ACTIVE",
      "LOCAL",
      now,
      now
    );
    mapper.insertAccount(insert);
    mapper.insertProfile(insert);
    mapper.insertLocalAuthProvider(insert);
    mapper.assignRole(account.id(), account.roleCode(), now);
    mapper.assignQuotaPlan(account.id(), account.quotaPlanCode(), now);
    account.featureCodes().forEach(featureCode -> mapper.enableFeature(account.id(), featureCode, now));
    return true;
  }

  @Transactional
  public FixtureAccountResult restoreFixtureAccount(AccountProvisioningSpec account) {
    String accountIdByEmail = mapper.findIdByEmail(account.email());
    String emailByAccountId = mapper.findEmailById(account.id());
    if (accountIdByEmail == null && emailByAccountId == null) {
      provisionActiveAccount(account);
      return FixtureAccountResult.CREATED;
    }
    if (accountIdByEmail == null || (emailByAccountId != null && !account.email().equals(emailByAccountId))) {
      throw new IllegalStateException("Fixture Account identity conflicts with existing data");
    }

    // Existing local databases may contain the same fixture email under a legacy
    // Prisma/CUID primary key. Reuse that durable identity instead of failing
    // startup; the fixture remains protected against an ID/email collision.
    AccountProvisioningSpec effectiveAccount = account.id().equals(accountIdByEmail)
      ? account
      : new AccountProvisioningSpec(
        accountIdByEmail,
        account.email(),
        account.nickname(),
        account.password(),
        account.roleCode(),
        account.quotaPlanCode(),
        account.featureCodes()
      );

    Instant now = clock.instant();
    mapper.resetFixtureAccount(effectiveAccount.id(), effectiveAccount.nickname(), passwordHasher.hash(effectiveAccount.password()), now);
    mapper.resetFixtureProfile(effectiveAccount.id(), effectiveAccount.nickname(), now);
    mapper.revokeSessions(effectiveAccount.id(), now);
    mapper.clearRoleAssignments(effectiveAccount.id());
    mapper.clearQuotaAssignments(effectiveAccount.id());
    mapper.clearFeatureAssignments(effectiveAccount.id());
    mapper.assignRole(effectiveAccount.id(), effectiveAccount.roleCode(), now);
    mapper.assignQuotaPlan(effectiveAccount.id(), effectiveAccount.quotaPlanCode(), now);
    effectiveAccount.featureCodes().forEach(featureCode -> mapper.enableFeature(effectiveAccount.id(), featureCode, now));
    return FixtureAccountResult.RESTORED;
  }

  @Transactional
  public boolean bootstrapFirstAdministrator(String email, String nickname, String password) {
    if (mapper.countAdminAssignments() > 0) {
      return false;
    }
    if (mapper.countByEmail(email) > 0) {
      throw new IllegalStateException("First-admin bootstrap refuses to overwrite an existing Account");
    }
    return provisionActiveAccount(new AccountProvisioningSpec(
      "bootstrap-admin",
      email,
      nickname,
      password,
      "ADMIN",
      "ADMIN_FULL",
      allFeatures()
    ));
  }

  public static List<String> allFeatures() {
    return List.of(
      "admin.portal",
      "gameplay.core",
      "gameplay.custom-world",
      "gameplay.history-export",
      "gameplay.premium-models",
      "ops.console"
    );
  }

  public enum FixtureAccountResult {
    CREATED,
    RESTORED
  }
}
