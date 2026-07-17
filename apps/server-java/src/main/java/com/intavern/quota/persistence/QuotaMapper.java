package com.intavern.quota.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface QuotaMapper {

  String lockAccount(@Param("accountId") String accountId);

  List<QuotaLimitRecord> listLimits(@Param("quotaPlanRevisionId") String quotaPlanRevisionId);

  Optional<EffectiveQuotaPlanRecord> findEffectivePlan(
    @Param("accountId") String accountId,
    @Param("now") Instant now
  );

  QuotaConsumptionRecord consumption(
    @Param("accountId") String accountId,
    @Param("metric") String metric,
    @Param("windowStart") Instant windowStart,
    @Param("windowEnd") Instant windowEnd,
    @Param("now") Instant now
  );

  void insertReservation(
    @Param("reservationId") String reservationId,
    @Param("attemptId") String attemptId,
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("quotaPlanRevisionId") String quotaPlanRevisionId,
    @Param("reservedTurns") int reservedTurns,
    @Param("reservedTokens") int reservedTokens,
    @Param("now") Instant now,
    @Param("expiresAt") Instant expiresAt
  );

  void insertAdjustment(
    @Param("adjustment") QuotaAdjustmentRecord adjustment
  );

  void insertAdjustmentAudit(
    @Param("auditId") String auditId,
    @Param("requestId") String requestId,
    @Param("adjustment") QuotaAdjustmentRecord adjustment
  );

  Optional<QuotaAdjustmentRecord> findAdjustment(@Param("adjustmentId") String adjustmentId);

  Optional<ExpiredReservationRecord> findExpiredReservationForUpdate(@Param("now") Instant now);

  int failExpiredAttempt(@Param("attemptId") String attemptId, @Param("now") Instant now);

  int releaseExpiredReservation(@Param("attemptId") String attemptId, @Param("now") Instant now);

  int completeExpiredGenerationJob(@Param("attemptId") String attemptId, @Param("now") Instant now);
}
