package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.intavern.auth.persistence.AccountVerificationTokenInsert;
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
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

class AccountVerificationMailServiceTest {

  private static final Instant NOW = Instant.parse("2026-07-22T04:00:00Z");

  private AuthMapper authMapper;
  private AccountMailDeliveryQueue deliveryQueue;
  private AccountVerificationMailService service;

  @BeforeEach
  void setUp() {
    authMapper = Mockito.mock(AuthMapper.class);
    deliveryQueue = Mockito.mock(AccountMailDeliveryQueue.class);
    service = new AccountVerificationMailService(
      authMapper,
      new TokenService(),
      Clock.fixed(NOW, ZoneOffset.UTC),
      1_800,
      60,
      deliveryQueue
    );
  }

  @Test
  void initialDeliveryPersistsItsTokenAndQueuesRecoverableProviderWork() {
    service.queueInitial("account-pending", "pending@example.com", NOW);

    ArgumentCaptor<AccountVerificationTokenInsert> token =
      ArgumentCaptor.forClass(AccountVerificationTokenInsert.class);
    ArgumentCaptor<VerificationMailDeliveryInsert> delivery =
      ArgumentCaptor.forClass(VerificationMailDeliveryInsert.class);
    ArgumentCaptor<AccountMailDeliveryCommand> command =
      ArgumentCaptor.forClass(AccountMailDeliveryCommand.class);
    verify(authMapper).insertVerificationToken(token.capture());
    verify(authMapper).insertVerificationMailDelivery(delivery.capture());
    verify(deliveryQueue).enqueue(command.capture());
    assertThat(command.getValue().deliveryId()).isEqualTo(delivery.getValue().id());
    assertThat(command.getValue().accountId()).isEqualTo("account-pending");
    assertThat(command.getValue().purpose()).isEqualTo(MailDeliveryPurpose.EMAIL_VERIFICATION);
    assertThat(command.getValue().recipient()).isEqualTo("pending@example.com");
    assertThat(command.getValue().expiresAt()).isEqualTo(NOW.plusSeconds(1_800));
    assertThat(new TokenService().sha256Hex(command.getValue().rawToken()))
      .isEqualTo(token.getValue().tokenHash());
  }

  @Test
  void queueFailurePropagatesSoTheBusinessTransactionCannotCommitWithoutAJob() {
    doThrow(new IllegalStateException("payload protection unavailable"))
      .when(deliveryQueue).enqueue(any());

    assertThatThrownBy(() -> service.queueInitial("account-pending", "pending@example.com", NOW))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("payload protection unavailable");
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
    verify(deliveryQueue, never()).enqueue(any());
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
    verify(deliveryQueue).enqueue(org.mockito.ArgumentMatchers.argThat(command ->
      command.deliveryId().equals(result.deliveryId())
        && command.purpose() == MailDeliveryPurpose.EMAIL_VERIFICATION
        && "account-pending".equals(command.accountId())
        && "pending@example.com".equals(command.recipient())
        && NOW.plusSeconds(1_800).equals(command.expiresAt())
    ));
  }

  @Test
  void resendCannotBypassAnIndeterminateVerificationAwaitingReconciliation() {
    when(authMapper.findAccountByIdForUpdate("account-pending")).thenReturn(Optional.of(pendingAccount()));
    when(authMapper.hasVerificationReconciliationRequired("account-pending")).thenReturn(true);

    assertThatThrownBy(() -> service.resend("account-pending"))
      .isInstanceOfSatisfying(BusinessException.class, exception ->
        assertThat(exception.errorCode()).isEqualTo(ErrorCode.CONFLICT)
      );

    verify(authMapper, never()).findLatestVerificationMailDelivery(any());
    verify(authMapper, never()).invalidateUnusedVerificationTokens(any(), any());
    verify(authMapper, never()).insertVerificationMailDelivery(any());
    verify(deliveryQueue, never()).enqueue(any());
  }

  @Test
  void confirmedNotSentCannotAdoptAnUnrelatedLatestDeliveryAsItsSuccessor() {
    when(authMapper.findAccountByIdForUpdate("account-pending")).thenReturn(Optional.of(pendingAccount()));
    when(authMapper.findLatestVerificationMailDelivery("account-pending")).thenReturn(Optional.of(
      delivery("delivery-newer", NOW.minusSeconds(1))
    ));

    assertThatThrownBy(() ->
      service.replaceAfterConfirmedNotSent("delivery-older", "account-pending")
    )
      .isInstanceOfSatisfying(BusinessException.class, exception ->
        assertThat(exception.errorCode()).isEqualTo(ErrorCode.CONFLICT)
      );

    verify(authMapper, never()).invalidateUnusedVerificationTokens(any(), any());
    verify(authMapper, never()).insertVerificationMailDelivery(any());
    verify(deliveryQueue, never()).enqueue(any());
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
    verify(deliveryQueue, never()).enqueue(any());
  }

  private AuthAccountRecord pendingAccount() {
    return new AuthAccountRecord(
      "account-pending", "pending@example.com", "pending", "hash", "USER", "PENDING_VERIFICATION",
      "pending", "zh-CN", "Asia/Shanghai"
    );
  }

  private VerificationMailDeliveryRecord delivery(String id, Instant createdAt) {
    return new VerificationMailDeliveryRecord(
      id, "account-pending", "SENT", null, 1, createdAt, null,
      createdAt.plusSeconds(1_800), createdAt, createdAt
    );
  }
}
