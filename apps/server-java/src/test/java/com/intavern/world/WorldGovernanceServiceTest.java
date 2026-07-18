package com.intavern.world;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.generation.GenerationExecutionRegistry;
import com.intavern.world.dto.WorldReviewDecisionRequest;
import com.intavern.world.dto.WorldSafetyActionRequest;
import com.intavern.world.persistence.WorldGovernanceMapper;
import com.intavern.world.persistence.WorldGovernanceRecord;
import com.intavern.world.persistence.WorldReviewRecord;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class WorldGovernanceServiceTest {

  private final WorldGovernanceMapper mapper = Mockito.mock(WorldGovernanceMapper.class);
  private final GenerationExecutionRegistry executions = Mockito.mock(GenerationExecutionRegistry.class);
  private final WorldGovernanceService service = new WorldGovernanceService(
    mapper, new ObjectMapper(), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), executions
  );

  @Test
  void safetyBlockTakesPrecedenceOverPublicationApproval() {
    WorldGovernanceRecord blocked = governance("SUBMITTED", "BLOCK", 0);
    when(mapper.findReviewForUpdate("review-1"))
      .thenReturn(Optional.of(new WorldReviewRecord("review-1", "revision-1", "SUBMITTED", 0, "creator")));
    when(mapper.lockRevision("revision-1")).thenReturn(Optional.of("revision-1"));
    when(mapper.findGovernance("revision-1")).thenReturn(Optional.of(blocked));

    assertThatThrownBy(() -> service.decide(
      "admin", "review-1", "approved",
      new WorldReviewDecisionRequest(0, "looks good", List.of()), "trace-1"
    )).isInstanceOfSatisfying(BusinessException.class, error ->
      org.assertj.core.api.Assertions.assertThat(error.errorCode()).isEqualTo(ErrorCode.CONFLICT)
    );

    verify(mapper, never()).updateReviewDecision(any(), any(Integer.class), any(), any(), any(), any(), any());
  }

  @Test
  void blockingAppendsEventAndConvergesOnlyActiveGenerationWork() {
    when(mapper.lockRevision("revision-1")).thenReturn(Optional.of("revision-1"));
    when(mapper.findGovernance("revision-1"))
      .thenReturn(Optional.of(governance("APPROVED", null, null)))
      .thenReturn(Optional.of(governance("APPROVED", "BLOCK", 1)));
    when(mapper.nextSafetyEventNo("revision-1")).thenReturn(1);
    when(mapper.findActiveAttemptIdsForRevision("revision-1")).thenReturn(List.of("attempt-1"));

    service.safetyAction(
      "admin", "revision-1", "block",
      new WorldSafetyActionRequest(0, "POLICY_VIOLATION", "evidence confirmed", List.of("case-1")),
      "trace-1"
    );

    verify(mapper).insertSafetyEvent(
      any(), eq("revision-1"), eq(1), eq("BLOCK"), eq("POLICY_VIOLATION"),
      eq("evidence confirmed"), eq("[\"case-1\"]"), eq("admin"), eq("trace-1"), eq(Instant.EPOCH)
    );
    verify(mapper).failActiveAttemptsForRevision("revision-1", Instant.EPOCH);
    verify(mapper).releaseReservationsForRevision("revision-1", Instant.EPOCH);
    verify(mapper).completeJobsForRevision("revision-1", Instant.EPOCH);
    verify(mapper).failProviderRequestsForRevision("revision-1", Instant.EPOCH);
    verify(executions).requestCancellation("attempt-1");
  }

  private WorldGovernanceRecord governance(String reviewStatus, String safetyAction, Integer safetyEventNo) {
    return new WorldGovernanceRecord(
      "world-1", "revision-1", "CUSTOM_ONE", "Test World", "creator", "PRIVATE", 1,
      "ACTIVE", "PASSED", "review-1", 1, reviewStatus, 0, null, "[]",
      safetyAction, safetyEventNo, safetyAction == null ? null : "POLICY_VIOLATION",
      safetyAction == null ? null : "blocked", "[]", null, null, "{}", Instant.EPOCH, Instant.EPOCH
    );
  }
}
