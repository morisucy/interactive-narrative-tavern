package com.intavern.auth;

import com.intavern.auth.AccountMailDeliveryJobService.MailDeliveryWorkUnavailableException;
import com.intavern.auth.AccountMailDeliveryJobService.PreparedDelivery;
import com.intavern.auth.MailPayloadProtector.MailPayloadProtectionException;
import com.intavern.config.MailJobRunnerProperties;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Executes one fenced Account Mail Delivery Job without ever blindly redelivering SMTP uncertainty. */
@Component
public class AccountMailDeliveryJobRunner {

  private static final Logger LOGGER = LoggerFactory.getLogger(AccountMailDeliveryJobRunner.class);
  private static final String RETRY_EXHAUSTED = "MAIL_RETRY_EXHAUSTED";
  private static final String RECOVERY_TOKEN_UNAVAILABLE = "MAIL_RECOVERY_TOKEN_UNAVAILABLE";
  private static final String RECOVERY_PAYLOAD_UNAVAILABLE = "MAIL_RECOVERY_PAYLOAD_UNAVAILABLE";
  private static final String UNCLASSIFIED_PROVIDER_FAILURE = "MAIL_DELIVERY_UNCLASSIFIED";

  private final AccountMailDeliveryJobService jobs;
  private final AccountVerificationMailService verificationMailService;
  private final AccountMailDelivery mailDelivery;
  private final MailJobRunnerProperties properties;
  private final Clock clock;
  private final String workerId = UUID.randomUUID().toString();
  private final ScheduledExecutorService leaseRenewals = Executors.newSingleThreadScheduledExecutor(runnable -> {
    Thread thread = new Thread(runnable, "intavern-mail-lease-renewal");
    thread.setDaemon(true);
    return thread;
  });

  public AccountMailDeliveryJobRunner(
    AccountMailDeliveryJobService jobs,
    AccountVerificationMailService verificationMailService,
    AccountMailDelivery mailDelivery,
    MailJobRunnerProperties properties,
    Clock clock
  ) {
    this.jobs = jobs;
    this.verificationMailService = verificationMailService;
    this.mailDelivery = mailDelivery;
    this.properties = properties;
    this.clock = clock;
  }

  public boolean runOne() {
    if (jobs.quarantineOneExpiredProviderCall()) {
      return true;
    }
    AccountMailDeliveryJobClaim claim = jobs.claimNext(nextLeaseOwner());
    if (claim == null) {
      return false;
    }
    runClaim(claim);
    return true;
  }

  public boolean runDelivery(String deliveryId) {
    AccountMailDeliveryJobClaim claim = jobs.claimDelivery(deliveryId, nextLeaseOwner());
    if (claim == null) {
      return false;
    }
    runClaim(claim);
    return true;
  }

  private void runClaim(AccountMailDeliveryJobClaim claim) {
    PreparedDelivery prepared;
    try {
      prepared = jobs.prepareProviderCall(claim, clock.instant());
    } catch (MailDeliveryWorkUnavailableException exception) {
      replaceOrDeadLetterUnavailableWork(claim, exception);
      return;
    } catch (MailPayloadProtectionException exception) {
      replaceOrDeadLetterUnavailablePayload(claim);
      return;
    } catch (AccountMailDeliveryLeaseLostException exception) {
      return;
    }

    try (LeaseHeartbeat heartbeat = startHeartbeat(claim)) {
      try {
        mailDelivery.deliver(prepared.command());
      } catch (MailDeliveryFailure failure) {
        finishClassifiedFailure(claim, prepared, failure, heartbeat);
        return;
      } catch (RuntimeException exception) {
        finishIndeterminate(claim, UNCLASSIFIED_PROVIDER_FAILURE, heartbeat);
        return;
      }
      if (!heartbeat.leaseLost()) {
        finishSafely(() -> jobs.markSent(claim), claim.deliveryId());
      }
    }
  }

  private void finishClassifiedFailure(
    AccountMailDeliveryJobClaim claim,
    PreparedDelivery prepared,
    MailDeliveryFailure failure,
    LeaseHeartbeat heartbeat
  ) {
    if (heartbeat.leaseLost()) {
      return;
    }
    switch (failure.failureClass()) {
      case TRANSIENT -> retryOrDeadLetter(claim, prepared, failure.errorCode());
      case PERMANENT -> finishSafely(
        () -> jobs.deadLetter(
          claim,
          MailDeliveryFailureClass.PERMANENT,
          failure.errorCode(),
          failure.errorCode()
        ),
        claim.deliveryId()
      );
      case INDETERMINATE -> finishIndeterminate(claim, failure.errorCode(), heartbeat);
    }
  }

  private void retryOrDeadLetter(
    AccountMailDeliveryJobClaim claim,
    PreparedDelivery prepared,
    String errorCode
  ) {
    long retryDelayMs = retryDelayMs(claim.deliveryId(), prepared.attemptCount());
    if (prepared.attemptCount() < properties.maxAttempts()) {
      finishSafely(
        () -> jobs.retryOrDeadLetterBeforeExpiry(
          claim,
          retryDelayMs,
          prepared.command().expiresAt(),
          errorCode,
          RETRY_EXHAUSTED
        ),
        claim.deliveryId()
      );
      return;
    }
    finishSafely(
      () -> jobs.deadLetter(
        claim,
        MailDeliveryFailureClass.TRANSIENT,
        errorCode,
        RETRY_EXHAUSTED
      ),
      claim.deliveryId()
    );
  }

  private void finishIndeterminate(
    AccountMailDeliveryJobClaim claim,
    String errorCode,
    LeaseHeartbeat heartbeat
  ) {
    if (!heartbeat.leaseLost()) {
      finishSafely(
        () -> jobs.requireReconciliation(claim, errorCode),
        claim.deliveryId()
      );
    }
  }

  private void replaceOrDeadLetterUnavailableWork(
    AccountMailDeliveryJobClaim claim,
    MailDeliveryWorkUnavailableException exception
  ) {
    String errorCode = switch (exception.reason()) {
      case TOKEN_UNAVAILABLE, TOKEN_EXPIRED, TOKEN_MISMATCH -> RECOVERY_TOKEN_UNAVAILABLE;
      case PAYLOAD_UNAVAILABLE -> RECOVERY_PAYLOAD_UNAVAILABLE;
    };
    if (replaceUnavailableVerification(claim, errorCode)) {
      return;
    }
    finishSafely(
      () -> jobs.deadLetter(
        claim,
        MailDeliveryFailureClass.PERMANENT,
        errorCode,
        errorCode
      ),
      claim.deliveryId()
    );
  }

  private void replaceOrDeadLetterUnavailablePayload(AccountMailDeliveryJobClaim claim) {
    if (replaceUnavailableVerification(claim, RECOVERY_PAYLOAD_UNAVAILABLE)) {
      return;
    }
    finishSafely(
      () -> jobs.deadLetter(
        claim,
        MailDeliveryFailureClass.PERMANENT,
        RECOVERY_PAYLOAD_UNAVAILABLE,
        RECOVERY_PAYLOAD_UNAVAILABLE
      ),
      claim.deliveryId()
    );
  }

  private boolean replaceUnavailableVerification(
    AccountMailDeliveryJobClaim claim,
    String errorCode
  ) {
    try {
      return verificationMailService.replaceUnavailable(claim, errorCode);
    } catch (AccountMailDeliveryLeaseLostException exception) {
      return true;
    } catch (RuntimeException exception) {
      LOGGER.error(
        "Account verification mail replacement failed deliveryId={}",
        claim.deliveryId()
      );
      return true;
    }
  }

  private LeaseHeartbeat startHeartbeat(AccountMailDeliveryJobClaim claim) {
    AtomicBoolean leaseLost = new AtomicBoolean(false);
    ScheduledFuture<?> future = leaseRenewals.scheduleAtFixedRate(
      () -> {
        if (leaseLost.get()) {
          return;
        }
        try {
          jobs.renew(claim);
        } catch (RuntimeException exception) {
          leaseLost.set(true);
          LOGGER.warn("Account Mail Delivery lease renewal failed deliveryId={}", claim.deliveryId());
        }
      },
      properties.leaseRenewIntervalMs(),
      properties.leaseRenewIntervalMs(),
      TimeUnit.MILLISECONDS
    );
    return new LeaseHeartbeat(leaseLost, future);
  }

  private long retryDelayMs(String deliveryId, int attemptCount) {
    int exponent = Math.max(0, Math.min(attemptCount - 1, 20));
    long multiplier = 1L << exponent;
    long base;
    try {
      base = Math.multiplyExact(properties.baseRetryDelayMs(), multiplier);
    } catch (ArithmeticException exception) {
      base = properties.maxRetryDelayMs();
    }
    base = Math.min(base, properties.maxRetryDelayMs());
    long availableJitter = properties.maxRetryDelayMs() - base;
    long jitterRange = Math.min(availableJitter, Math.max(1, base / 10));
    long jitter = Math.floorMod(deliveryId.hashCode(), jitterRange + 1);
    return base + jitter;
  }

  private void finishSafely(Runnable transition, String deliveryId) {
    try {
      transition.run();
    } catch (AccountMailDeliveryLeaseLostException exception) {
      // A newer owner or quarantine decision is authoritative.
    } catch (RuntimeException exception) {
      // The persisted provider-start marker makes later recovery quarantine this work.
      LOGGER.error("Account Mail Delivery finalization failed deliveryId={}", deliveryId);
    }
  }

  private String nextLeaseOwner() {
    return workerId + ":" + UUID.randomUUID();
  }

  @PreDestroy
  void shutdown() {
    leaseRenewals.shutdown();
    try {
      if (!leaseRenewals.awaitTermination(properties.shutdownGraceMs(), TimeUnit.MILLISECONDS)) {
        leaseRenewals.shutdownNow();
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      leaseRenewals.shutdownNow();
    }
  }

  private record LeaseHeartbeat(
    AtomicBoolean leaseLostState,
    ScheduledFuture<?> future
  ) implements AutoCloseable {

    boolean leaseLost() {
      return leaseLostState.get();
    }

    @Override
    public void close() {
      future.cancel(false);
    }
  }
}
