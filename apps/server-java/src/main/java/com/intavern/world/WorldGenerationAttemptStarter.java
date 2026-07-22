package com.intavern.world;

import com.intavern.adventure.persistence.AdventureMapper;
import com.intavern.generation.GenerationProviderOverrideResolver;
import com.intavern.quota.QuotaService;
import com.intavern.world.persistence.EligibleWorldModelRecord;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Atomically creates the custom-world Attempt, quota reservation, and worker Job. */
@Service
public class WorldGenerationAttemptStarter {

  private final AdventureMapper mapper;
  private final QuotaService quota;
  private final Clock clock;
  private final GenerationProviderOverrideResolver providerOverrides;

  public WorldGenerationAttemptStarter(
    AdventureMapper mapper,
    QuotaService quota,
    Clock clock,
    GenerationProviderOverrideResolver providerOverrides
  ) {
    this.mapper = mapper;
    this.quota = quota;
    this.clock = clock;
    this.providerOverrides = providerOverrides;
  }

  @Transactional
  public String start(
    String accountId,
    EligibleWorldModelRecord model,
    String commandId,
    String prompt
  ) {
    String attemptId = UUID.randomUUID().toString();
    Instant now = clock.instant();
    String providerScope = "custom-world:" + accountId;
    String ephemeralRevisionId = providerOverrides.activeRevisionId(providerScope).orElse(null);
    mapper.insertCustomWorldAttempt(
      attemptId, accountId, commandId, model.modelProfileRevisionId(),
      ephemeralRevisionId, model.generationPolicyReleaseId(), prompt, commandId, now
    );
    quota.reserveCustomWorld(
      attemptId, accountId, model.quotaPlanRevisionId(), model.maxTokensPerAttempt(), now
    );
    mapper.insertGenerationJob(UUID.randomUUID().toString(), attemptId, now);
    return attemptId;
  }
}
