package com.intavern.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.intavern.account.persistence.AccountProvisioningMapper;
import com.intavern.security.PasswordHasher;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class AccountProvisioningServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-21T08:00:00Z");
  private static final String FIXTURE_ID = "fixture-admin";
  private static final String LEGACY_ID = "clx-legacy-admin";
  private static final String EMAIL = "admin@example.com";
  private static final String PASSWORD_HASH = "fixture-password-hash";

  private final AccountProvisioningMapper mapper = mock(AccountProvisioningMapper.class);
  private final PasswordHasher passwordHasher = mock(PasswordHasher.class);
  private final AccountProvisioningService service = new AccountProvisioningService(
    mapper,
    passwordHasher,
    Clock.fixed(NOW, ZoneOffset.UTC)
  );

  @Test
  void restoresLegacyAccountByTheIdCurrentlyBoundToTheFixtureEmail() {
    when(mapper.findIdByEmail(EMAIL)).thenReturn(LEGACY_ID);
    when(mapper.findEmailById(FIXTURE_ID)).thenReturn(null);
    when(passwordHasher.hash("Admin123456!")).thenReturn(PASSWORD_HASH);

    AccountProvisioningService.FixtureAccountResult result = service.restoreFixtureAccount(fixtureAccount());

    assertThat(result).isEqualTo(AccountProvisioningService.FixtureAccountResult.RESTORED);
    verifyIdentityLookups();
    verifyRestoredInto(LEGACY_ID);
  }

  @Test
  void rejectsWhenTheFixtureIdBelongsToAnotherEmailEvenIfTheFixtureEmailHasALegacyId() {
    when(mapper.findIdByEmail(EMAIL)).thenReturn(LEGACY_ID);
    when(mapper.findEmailById(FIXTURE_ID)).thenReturn("someone-else@example.com");

    assertThatThrownBy(() -> service.restoreFixtureAccount(fixtureAccount()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Fixture Account identity conflicts with existing data");

    verifyIdentityLookups();
    verifyNoInteractions(passwordHasher);
    verifyNoMoreInteractions(mapper);
  }

  @Test
  void rejectsWithoutOverwritingWhenTheFixtureEmailIsMissingAndTheFixtureIdIsOccupied() {
    when(mapper.findIdByEmail(EMAIL)).thenReturn(null);
    when(mapper.findEmailById(FIXTURE_ID)).thenReturn("someone-else@example.com");

    assertThatThrownBy(() -> service.restoreFixtureAccount(fixtureAccount()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Fixture Account identity conflicts with existing data");

    verifyIdentityLookups();
    verifyNoInteractions(passwordHasher);
    verifyNoMoreInteractions(mapper);
  }

  @Test
  void restoresNormallyWhenTheFixtureIdAndEmailAlreadyMatch() {
    when(mapper.findIdByEmail(EMAIL)).thenReturn(FIXTURE_ID);
    when(mapper.findEmailById(FIXTURE_ID)).thenReturn(EMAIL);
    when(passwordHasher.hash("Admin123456!")).thenReturn(PASSWORD_HASH);

    AccountProvisioningService.FixtureAccountResult result = service.restoreFixtureAccount(fixtureAccount());

    assertThat(result).isEqualTo(AccountProvisioningService.FixtureAccountResult.RESTORED);
    verifyIdentityLookups();
    verifyRestoredInto(FIXTURE_ID);
  }

  private AccountProvisioningSpec fixtureAccount() {
    return new AccountProvisioningSpec(
      FIXTURE_ID,
      EMAIL,
      "Local Admin",
      "Admin123456!",
      "ADMIN",
      "ADMIN_FULL",
      List.of("admin.portal", "ops.console")
    );
  }

  private void verifyIdentityLookups() {
    verify(mapper).findIdByEmail(EMAIL);
    verify(mapper).findEmailById(FIXTURE_ID);
  }

  private void verifyRestoredInto(String accountId) {
    verify(passwordHasher).hash("Admin123456!");
    verify(mapper).resetFixtureAccount(accountId, "Local Admin", PASSWORD_HASH, NOW);
    verify(mapper).resetFixtureProfile(accountId, "Local Admin", NOW);
    verify(mapper).revokeSessions(accountId, NOW);
    verify(mapper).clearRoleAssignments(accountId);
    verify(mapper).clearQuotaAssignments(accountId);
    verify(mapper).clearFeatureAssignments(accountId);
    verify(mapper).assignRole(accountId, "ADMIN", NOW);
    verify(mapper).assignQuotaPlan(accountId, "ADMIN_FULL", NOW);
    verify(mapper).enableFeature(accountId, "admin.portal", NOW);
    verify(mapper).enableFeature(accountId, "ops.console", NOW);
    verifyNoMoreInteractions(passwordHasher, mapper);
  }
}
