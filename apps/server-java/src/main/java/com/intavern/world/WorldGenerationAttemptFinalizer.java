package com.intavern.world;

import com.intavern.adventure.GenerationAttemptStatus;
import com.intavern.adventure.GenerationLeaseLostException;
import com.intavern.adventure.persistence.AdventureMapper;
import com.intavern.adventure.persistence.GenerationAttemptRow;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Atomically closes a custom-world Attempt with its quota ledger and worker Job. */
@Service
public class WorldGenerationAttemptFinalizer {

  private final AdventureMapper mapper;
  private final Clock clock;

  public WorldGenerationAttemptFinalizer(AdventureMapper mapper, Clock clock) {
    this.mapper = mapper;
    this.clock = clock;
  }

  @Transactional
  public void succeed(
    String accountId,
    String attemptId,
    String leaseOwner,
    int requestNo,
    String providerModel,
    int promptTokens,
    int completionTokens
  ) {
    assertLease(attemptId, leaseOwner);
    GenerationAttemptRow attempt = mapper.findAttemptForUpdate(accountId, attemptId)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    Instant now = clock.instant();
    mapper.markProviderRequestAccepted(attemptId, requestNo, now);
    mapper.markAttemptSucceeded(attemptId, providerModel, promptTokens, completionTokens, now);
    mapper.settleReservation(attemptId, promptTokens + completionTokens, now);
    mapper.insertQuotaUsage(
      UUID.randomUUID().toString(), attempt.reservationId(), attempt.attemptId(), accountId,
      null, null, promptTokens, completionTokens, now
    );
    mapper.markGenerationJobCompleted(attemptId, leaseOwner, now);
  }

  @Transactional
  public void fail(String accountId, String attemptId, String leaseOwner, String code, String message) {
    GenerationAttemptRow attempt = mapper.findAttemptForUpdate(accountId, attemptId).orElse(null);
    if (attempt == null || GenerationAttemptStatus.fromPersistence(attempt.status()).isTerminal()) return;
    assertLease(attemptId, leaseOwner);
    Instant now = clock.instant();
    mapper.markAttemptFailed(attemptId, GenerationAttemptStatus.FAILED.name(), code, message, now);
    mapper.releaseReservation(attemptId, now);
    mapper.markCancelledGenerationJobCompleted(attemptId, now);
  }

  private void assertLease(String attemptId, String leaseOwner) {
    if (mapper.lockValidGenerationJobLease(attemptId, leaseOwner, clock.instant()).isEmpty()) {
      throw new GenerationLeaseLostException(attemptId);
    }
  }
}
