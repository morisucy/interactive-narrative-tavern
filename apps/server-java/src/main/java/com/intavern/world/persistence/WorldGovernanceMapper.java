package com.intavern.world.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface WorldGovernanceMapper {

  List<WorldGovernanceRecord> listGovernance(
    @Param("reviewStatus") String reviewStatus,
    @Param("blocked") Boolean blocked
  );

  Optional<WorldGovernanceRecord> findGovernance(@Param("worldRevisionId") String worldRevisionId);

  Optional<String> lockRevision(@Param("worldRevisionId") String worldRevisionId);

  Optional<WorldReviewRecord> findReviewForUpdate(@Param("reviewId") String reviewId);

  int nextReviewAttemptNo(@Param("worldRevisionId") String worldRevisionId);

  int nextSafetyEventNo(@Param("worldRevisionId") String worldRevisionId);

  void insertReview(
    @Param("id") String id,
    @Param("worldRevisionId") String worldRevisionId,
    @Param("attemptNo") int attemptNo,
    @Param("submittedByAccountId") String submittedByAccountId,
    @Param("evidenceJson") String evidenceJson,
    @Param("now") Instant now
  );

  int updateReviewDecision(
    @Param("id") String id,
    @Param("expectedVersion") int expectedVersion,
    @Param("status") String status,
    @Param("reviewedByAccountId") String reviewedByAccountId,
    @Param("reason") String reason,
    @Param("evidenceJson") String evidenceJson,
    @Param("now") Instant now
  );

  int withdrawReview(
    @Param("id") String id,
    @Param("accountId") String accountId,
    @Param("expectedVersion") int expectedVersion,
    @Param("now") Instant now
  );

  void insertSafetyEvent(
    @Param("id") String id,
    @Param("worldRevisionId") String worldRevisionId,
    @Param("eventNo") int eventNo,
    @Param("action") String action,
    @Param("reasonCode") String reasonCode,
    @Param("reason") String reason,
    @Param("evidenceJson") String evidenceJson,
    @Param("operatorAccountId") String operatorAccountId,
    @Param("requestId") String requestId,
    @Param("now") Instant now
  );

  int updateWorldVisibility(
    @Param("worldId") String worldId,
    @Param("visibility") String visibility,
    @Param("now") Instant now
  );

  int failActiveAttemptsForRevision(
    @Param("worldRevisionId") String worldRevisionId,
    @Param("now") Instant now
  );

  List<String> findActiveAttemptIdsForRevision(@Param("worldRevisionId") String worldRevisionId);

  int releaseReservationsForRevision(
    @Param("worldRevisionId") String worldRevisionId,
    @Param("now") Instant now
  );

  int completeJobsForRevision(
    @Param("worldRevisionId") String worldRevisionId,
    @Param("now") Instant now
  );

  int failProviderRequestsForRevision(
    @Param("worldRevisionId") String worldRevisionId,
    @Param("now") Instant now
  );

  void insertAudit(
    @Param("id") String id,
    @Param("operatorAccountId") String operatorAccountId,
    @Param("action") String action,
    @Param("targetId") String targetId,
    @Param("requestId") String requestId,
    @Param("detailJson") String detailJson,
    @Param("now") Instant now
  );
}
