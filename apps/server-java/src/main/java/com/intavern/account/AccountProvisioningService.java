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
  public boolean provisionActiveAccount(
    String id,
    String email,
    String nickname,
    String password,
    String roleCode,
    String quotaPlanCode,
    List<String> featureCodes
  ) {
    if (mapper.countByEmail(email) > 0) {
      return false;
    }
    Instant now = clock.instant();
    AccountProvisioningInsert account = new AccountProvisioningInsert(
      id,
      email,
      nickname,
      passwordHasher.hash(password),
      "ACTIVE",
      "LOCAL",
      now,
      now
    );
    mapper.insertAccount(account);
    mapper.insertProfile(account);
    mapper.insertLocalAuthProvider(account);
    mapper.assignRole(id, roleCode, now);
    mapper.assignQuotaPlan(id, quotaPlanCode, now);
    featureCodes.forEach(featureCode -> mapper.enableFeature(id, featureCode, now));
    return true;
  }

  @Transactional
  public boolean bootstrapFirstAdministrator(String email, String nickname, String password) {
    if (mapper.countAdminAssignments() > 0) {
      return false;
    }
    if (mapper.countByEmail(email) > 0) {
      throw new IllegalStateException("First-admin bootstrap refuses to overwrite an existing Account");
    }
    return provisionActiveAccount(
      "bootstrap-admin",
      email,
      nickname,
      password,
      "ADMIN",
      "ADMIN_FULL",
      allFeatures()
    );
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
}
