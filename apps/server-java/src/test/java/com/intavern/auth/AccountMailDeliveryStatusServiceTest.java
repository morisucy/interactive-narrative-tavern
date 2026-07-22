package com.intavern.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.intavern.auth.persistence.AccountMailDeliveryMapper;
import com.intavern.auth.persistence.VerificationMailDeliveryRecord;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mockito;

class AccountMailDeliveryStatusServiceTest {

  private static final Instant ATTEMPTED_AT = Instant.parse("2026-07-22T08:00:00Z");

  private AccountMailDeliveryMapper mapper;
  private AccountMailDeliveryStatusService service;

  @BeforeEach
  void setUp() {
    mapper = Mockito.mock(AccountMailDeliveryMapper.class);
    service = new AccountMailDeliveryStatusService(mapper);
  }

  @ParameterizedTest
  @EnumSource(MailDeliveryFailureClass.class)
  void failureClassSelectsItsStableTerminalStatus(MailDeliveryFailureClass failureClass) {
    String expectedStatus = switch (failureClass) {
      case TRANSIENT -> "RETRYABLE_FAILED";
      case PERMANENT -> "PERMANENT_FAILED";
      case INDETERMINATE -> "DELIVERY_INDETERMINATE";
    };
    when(mapper.markFailure(
      "delivery-1", expectedStatus, failureClass.name(), "SMTP_FAILURE", ATTEMPTED_AT
    )).thenReturn(1);

    service.markFailure("delivery-1", failureClass, "SMTP_FAILURE", ATTEMPTED_AT);

    verify(mapper).markFailure(
      "delivery-1", expectedStatus, failureClass.name(), "SMTP_FAILURE", ATTEMPTED_AT
    );
  }

  @Test
  void replayingTheSameTerminalDecisionIsIdempotent() {
    when(mapper.markFailure(
      "delivery-1", "PERMANENT_FAILED", "PERMANENT", "SMTP_RECIPIENT_REJECTED", ATTEMPTED_AT
    )).thenReturn(0);
    when(mapper.findById("delivery-1")).thenReturn(Optional.of(delivery(
      "PERMANENT_FAILED", MailDeliveryFailureClass.PERMANENT, "SMTP_RECIPIENT_REJECTED"
    )));

    assertThatCode(() -> service.markFailure(
      "delivery-1",
      MailDeliveryFailureClass.PERMANENT,
      "SMTP_RECIPIENT_REJECTED",
      ATTEMPTED_AT
    )).doesNotThrowAnyException();
  }

  @Test
  void rejectsProviderTextBeforeItCanReachPersistence() {
    assertThatThrownBy(() -> service.markFailure(
      "delivery-1",
      MailDeliveryFailureClass.INDETERMINATE,
      "smtp timeout for secret@example.com",
      ATTEMPTED_AT
    ))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage("errorCode must be a stable identifier");

    verifyNoInteractions(mapper);
  }

  @Test
  void aConflictingTerminalDecisionIsRejected() {
    when(mapper.markSent("delivery-1", ATTEMPTED_AT)).thenReturn(0);
    when(mapper.findById("delivery-1")).thenReturn(Optional.of(delivery(
      "DELIVERY_INDETERMINATE",
      MailDeliveryFailureClass.INDETERMINATE,
      "SMTP_DELIVERY_INDETERMINATE"
    )));

    assertThatThrownBy(() -> service.markSent("delivery-1", ATTEMPTED_AT))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("delivery-1");
  }

  private VerificationMailDeliveryRecord delivery(
    String status,
    MailDeliveryFailureClass failureClass,
    String errorCode
  ) {
    return new VerificationMailDeliveryRecord(
      "delivery-1",
      "account-1",
      status,
      failureClass,
      1,
      ATTEMPTED_AT,
      errorCode,
      ATTEMPTED_AT.plusSeconds(1_800),
      ATTEMPTED_AT.minusSeconds(1),
      ATTEMPTED_AT
    );
  }
}
