package com.intavern.adventure;

import com.intavern.adventure.AdventurePayloads.GenerationAttemptPayload;
import com.intavern.adventure.persistence.GenerationAttemptRow;
import com.intavern.config.GenerationRecoveryProperties;
import com.intavern.config.AppProperties;
import com.intavern.generation.SimulatedGenerationCrashException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class AdventureGenerationJobRunner {

  private final AdventureTransactionService adventures;
  private final GenerationTransactionService generations;
  private final AdventureGenerationExecutor executor;
  private final GenerationRecoveryProperties properties;
  private final Clock clock;
  private final String workerId = UUID.randomUUID().toString();

  public AdventureGenerationJobRunner(
    AdventureTransactionService adventures,
    GenerationTransactionService generations,
    AdventureGenerationExecutor executor,
    GenerationRecoveryProperties properties,
    AppProperties appProperties,
    Clock clock
  ) {
    this.adventures = adventures;
    this.generations = generations;
    this.executor = executor;
    this.properties = properties;
    this.clock = clock;
    long minimumLeaseMs = Math.addExact(
      Math.multiplyExact(appProperties.llm().requestTimeoutMs(), 2L),
      30_000L
    );
    if (properties.leaseDurationMs() < minimumLeaseMs) {
      throw new IllegalStateException(
        "Generation Job lease must cover two provider timeouts plus finalization margin"
      );
    }
  }

  public GenerationAttemptPayload runNow(String accountId, String attemptId) {
    Instant now = clock.instant();
    String leaseOwner = nextLeaseOwner();
    GenerationJobClaim claim = generations.claimGenerationJob(
      attemptId, leaseOwner, now, now.plusMillis(properties.leaseDurationMs())
    );
    if (claim == null) {
      return adventures.attemptResult(accountId, attemptId);
    }
    return runClaim(claim);
  }

  public boolean recoverOneAt(Instant now) {
    String leaseOwner = nextLeaseOwner();
    GenerationJobClaim claim = generations.claimNextGenerationJob(
      leaseOwner,
      now.minusMillis(properties.readyDelayMs()),
      now,
      now.plusMillis(properties.leaseDurationMs())
    );
    if (claim == null) {
      return false;
    }
    runClaim(claim);
    return true;
  }

  private GenerationAttemptPayload runClaim(GenerationJobClaim claim) {
    try {
      GenerationAttemptPayload result = executor.execute(
        claim.attemptId(), claim.deliveryCount() > 1, claim.leaseOwner()
      );
      if (GenerationAttemptStatus.fromPersistence(result.status()).isTerminal()) {
        generations.completeGenerationJob(claim.attemptId(), claim.leaseOwner());
      }
      return result;
    } catch (GenerationLeaseLostException exception) {
      GenerationAttemptRow work = generations.generationWork(claim.attemptId());
      return adventures.attemptResult(work.accountId(), work.attemptId());
    } catch (SimulatedGenerationCrashException exception) {
      GenerationAttemptRow work = generations.generationWork(claim.attemptId());
      return adventures.attemptResult(work.accountId(), work.attemptId());
    } catch (RuntimeException exception) {
      try {
        return handleUnexpectedFailure(claim);
      } catch (GenerationLeaseLostException leaseLost) {
        GenerationAttemptRow work = generations.generationWork(claim.attemptId());
        return adventures.attemptResult(work.accountId(), work.attemptId());
      }
    }
  }

  private GenerationAttemptPayload handleUnexpectedFailure(GenerationJobClaim claim) {
    generations.recordGenerationJobError(
      claim.attemptId(), claim.leaseOwner(), "RECOVERY_HANDLER_FAILURE"
    );
    GenerationAttemptRow work = generations.generationWork(claim.attemptId());
    if (claim.deliveryCount() < 3) {
      return adventures.attemptResult(work.accountId(), work.attemptId());
    }
    generations.failAttempt(
      work.accountId(),
      work.attemptId(),
      GenerationAttemptStatus.FAILED,
      "RECOVERY_HANDLER_FAILURE",
      "Generation recovery failed after three deliveries",
      claim.leaseOwner()
    );
    generations.completeGenerationJob(claim.attemptId(), claim.leaseOwner());
    return adventures.attemptResult(work.accountId(), work.attemptId());
  }

  private String nextLeaseOwner() {
    return workerId + ":" + UUID.randomUUID();
  }
}
