package com.intavern.auth.persistence;

import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AccountMailDeliveryJobMapper {

  void insertJob(AccountMailDeliveryJobInsert job);

  void insertPayload(AccountMailDeliveryPayloadInsert payload);

  Optional<AccountMailDeliveryPayloadRow> findPayload(
    @Param("deliveryId") String deliveryId
  );

  Optional<AccountMailDeliveryJobRow> findClaimableById(
    @Param("jobId") String jobId
  );

  Optional<AccountMailDeliveryJobRow> findNextClaimable();

  int claim(
    @Param("jobId") String jobId,
    @Param("expectedFenceToken") long expectedFenceToken,
    @Param("leaseOwner") String leaseOwner,
    @Param("leaseDurationMs") long leaseDurationMs
  );

  Optional<AccountMailDeliveryWorkRow> findWorkForLease(
    @Param("jobId") String jobId,
    @Param("leaseOwner") String leaseOwner,
    @Param("fenceToken") long fenceToken
  );

  int markProviderStarted(
    @Param("jobId") String jobId,
    @Param("leaseOwner") String leaseOwner,
    @Param("fenceToken") long fenceToken
  );

  int renewLease(
    @Param("jobId") String jobId,
    @Param("leaseOwner") String leaseOwner,
    @Param("fenceToken") long fenceToken,
    @Param("leaseDurationMs") long leaseDurationMs
  );

  int scheduleRetry(
    @Param("jobId") String jobId,
    @Param("leaseOwner") String leaseOwner,
    @Param("fenceToken") long fenceToken,
    @Param("retryDelayMs") long retryDelayMs,
    @Param("expiresAtEpochMs") long expiresAtEpochMs,
    @Param("failureClass") String failureClass,
    @Param("errorCode") String errorCode
  );

  int transitionJobTerminal(
    @Param("jobId") String jobId,
    @Param("leaseOwner") String leaseOwner,
    @Param("fenceToken") long fenceToken,
    @Param("status") String status,
    @Param("failureClass") String failureClass,
    @Param("errorCode") String errorCode
  );

  int transitionDeliveryTerminal(
    @Param("deliveryId") String deliveryId,
    @Param("leaseOwner") String leaseOwner,
    @Param("fenceToken") long fenceToken,
    @Param("status") String status,
    @Param("failureClass") String failureClass,
    @Param("errorCode") String errorCode,
    @Param("terminalReasonCode") String terminalReasonCode
  );

  List<AccountMailDeliveryJobRow> findExpiredStarted(@Param("limit") int limit);

  int quarantineExpiredStarted(
    @Param("jobId") String jobId,
    @Param("leaseOwner") String leaseOwner,
    @Param("fenceToken") long fenceToken,
    @Param("errorCode") String errorCode
  );

  int deletePayload(
    @Param("deliveryId") String deliveryId,
    @Param("leaseOwner") String leaseOwner,
    @Param("fenceToken") long fenceToken
  );

  Optional<AccountMailDeliveryJobRow> findJobByDeliveryId(
    @Param("deliveryId") String deliveryId
  );

  AccountMailDeliveryJobSummaryRow summarizeJobs();
}
