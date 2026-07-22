package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.intavern.auth.persistence.AuthAccountRecord;
import com.intavern.auth.persistence.AuthMapper;
import com.intavern.auth.persistence.VerificationMailDeliveryInsert;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.security.TokenService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

class AccountVerificationMailServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-22T04:00:00Z");

  private AuthMapper authMapper;
  private AccountMailDelivery verificationDelivery;
  private AccountVerificationMailService service;

  @BeforeEach
  void setUp() {
    authMapper = Mockito.mock(AuthMapper.class);
    verificationDelivery = Mockito.mock(AccountMailDelivery.class);
    service = new AccountVerificationMailService(
      authMapper,
      new TokenService(),
      Clock.fixed(NOW, ZoneOffset.UTC),
      1_800,
      60,
      verificationDelivery
    );
  }

  @Test
  void deliveryFailureLeavesADurableRetryableStatus() {
    doThrow(new IllegalStateException("mail offline"))
      .when(verificationDelivery).deliver(any());

    service.queueInitial("account-pending", "pending@example.com", NOW);

    ArgumentCaptor<VerificationMailDeliveryInsert> queued =
      ArgumentCaptor.forClass(VerificationMailDeliveryInsert.class);
    verify(authMapper).insertVerificationMailDelivery(queued.capture());
    verify(authMapper).markVerificationMailDeliveryFailed(
      queued.getValue().id(), "DELIVERY_UNAVAILABLE", NOW
    );
    verify(authMapper, never()).markVerificationMailDeliverySent(any(), any());
  }

  @Test
  void committedRegistrationQueuesProviderWorkOffTheRequestThread() {
    List<Runnable> queued = new ArrayList<>();
    service = new AccountVerificationMailService(
      authMapper,
      new TokenService(),
      Clock.fixed(NOW, ZoneOffset.UTC),
      1_800,
      60,
      verificationDelivery,
      new VerificationDeliveryStatusService(authMapper),
      queued::add
    );

    service.queueInitial("account-pending", "pending@example.com", NOW);

    assertThat(queued).hasSize(1);
    verifyNoInteractions(verificationDelivery);
    queued.get(0).run();
    verify(verificationDelivery).deliver(org.mockito.ArgumentMatchers.argThat(command ->
      command.purpose() == MailDeliveryPurpose.EMAIL_VERIFICATION
        && "pending@example.com".equals(command.recipient())
        && NOW.plusSeconds(1_800).equals(command.expiresAt())
    ));
  }

  @Test
  void resendIsRateLimitedBeforeItInvalidatesTheCurrentToken() {
    when(authMapper.findAccountByIdForUpdate("account-pending")).thenReturn(Optional.of(pendingAccount()));
    when(authMapper.findLatestVerificationMailDelivery("account-pending")).thenReturn(Optional.of(
      delivery("delivery-current", NOW.minusSeconds(30))
    ));

    assertThatThrownBy(() -> service.resend("account-pending"))
      .isInstanceOfSatisfying(BusinessException.class, exception ->
        assertThat(exception.errorCode()).isEqualTo(ErrorCode.RATE_LIMITED)
      );

    verify(authMapper, never()).invalidateUnusedVerificationTokens(any(), any());
    verify(authMapper, never()).insertVerificationMailDelivery(any());
  }

  @Test
  void resendInvalidatesPriorTokensAndQueuesOneNewSingleUseToken() {
    when(authMapper.findAccountByIdForUpdate("account-pending")).thenReturn(Optional.of(pendingAccount()));
    when(authMapper.findLatestVerificationMailDelivery("account-pending")).thenReturn(Optional.of(
      delivery("delivery-old", NOW.minusSeconds(61))
    ));

    VerificationMailDeliveryRecord result = service.resend("account-pending");

    assertThat(result.status()).isEqualTo("PENDING");
    assertThat(result.expiresAt()).isEqualTo(NOW.plusSeconds(1_800));
    verify(authMapper).invalidateUnusedVerificationTokens("account-pending", NOW);
    verify(verificationDelivery).deliver(org.mockito.ArgumentMatchers.argThat(command ->
      command.purpose() == MailDeliveryPurpose.EMAIL_VERIFICATION
        && "pending@example.com".equals(command.recipient())
        && NOW.plusSeconds(1_800).equals(command.expiresAt())
    ));
    verify(authMapper).markVerificationMailDeliverySent(result.deliveryId(), NOW);
  }

  @Test
  void resendCannotForceVerificationForAnActiveAccount() {
    AuthAccountRecord active = new AuthAccountRecord(
      "account-active", "active@example.com", "active", "hash", "USER", "ACTIVE",
      "active", "zh-CN", "Asia/Shanghai"
    );
    when(authMapper.findAccountByIdForUpdate("account-active")).thenReturn(Optional.of(active));

    assertThatThrownBy(() -> service.resend("account-active"))
      .isInstanceOfSatisfying(BusinessException.class, exception ->
        assertThat(exception.errorCode()).isEqualTo(ErrorCode.CONFLICT)
      );

    verify(authMapper, never()).invalidateUnusedVerificationTokens(any(), any());
  }

  private AuthAccountRecord pendingAccount() {
    return new AuthAccountRecord(
      "account-pending", "pending@example.com", "pending", "hash", "USER", "PENDING_VERIFICATION",
      "pending", "zh-CN", "Asia/Shanghai"
    );
  }

  private VerificationMailDeliveryRecord delivery(String id, Instant createdAt) {
    return new VerificationMailDeliveryRecord(
      id, "account-pending", "SENT", 1, createdAt, null,
      createdAt.plusSeconds(1_800), createdAt, createdAt
    );
  }
}
