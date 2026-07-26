package com.intavern.auth.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AccountMailDeliveryReconciliationMapper {

  Instant selectDatabaseNow();

  Optional<AccountMailDeliveryReconciliationRecord> findReconciliation(
    @Param("deliveryId") String deliveryId,
    @Param("accountId") String accountId
  );

  Optional<AccountMailDeliveryReconciliationCandidate> findCandidateForUpdate(
    @Param("deliveryId") String deliveryId,
    @Param("accountId") String accountId
  );

  Optional<AccountMailDeliveryAdminRecord> findDelivery(
    @Param("deliveryId") String deliveryId,
    @Param("accountId") String accountId
  );

  List<AccountMailDeliveryAdminRecord> listDeliveries(@Param("accountId") String accountId);

  List<AccountMailDeliveryAdminRecord> listReconciliationRequired(@Param("limit") int limit);

  int resolveDelivery(
    @Param("deliveryId") String deliveryId,
    @Param("status") String status,
    @Param("failureClass") String failureClass,
    @Param("errorCode") String errorCode,
    @Param("terminalReasonCode") String terminalReasonCode
  );

  int resolveJob(
    @Param("deliveryId") String deliveryId,
    @Param("status") String status,
    @Param("failureClass") String failureClass,
    @Param("errorCode") String errorCode
  );

  void insertReconciliation(
    @Param("deliveryId") String deliveryId,
    @Param("accountId") String accountId,
    @Param("purpose") String purpose,
    @Param("decision") String decision,
    @Param("evidenceSource") String evidenceSource,
    @Param("evidenceReference") String evidenceReference,
    @Param("reason") String reason,
    @Param("priorFailureClass") String priorFailureClass,
    @Param("priorErrorCode") String priorErrorCode,
    @Param("resolutionAction") String resolutionAction,
    @Param("successorDeliveryId") String successorDeliveryId,
    @Param("operatorUserId") String operatorUserId,
    @Param("requestId") String requestId,
    @Param("resolvedAt") Instant resolvedAt
  );

  void insertAudit(
    @Param("id") String id,
    @Param("accountId") String accountId,
    @Param("deliveryId") String deliveryId,
    @Param("purpose") String purpose,
    @Param("decision") String decision,
    @Param("evidenceSource") String evidenceSource,
    @Param("evidenceReference") String evidenceReference,
    @Param("reason") String reason,
    @Param("priorErrorCode") String priorErrorCode,
    @Param("resolutionAction") String resolutionAction,
    @Param("successorDeliveryId") String successorDeliveryId,
    @Param("operatorUserId") String operatorUserId,
    @Param("requestId") String requestId,
    @Param("createdAt") Instant createdAt
  );
}
