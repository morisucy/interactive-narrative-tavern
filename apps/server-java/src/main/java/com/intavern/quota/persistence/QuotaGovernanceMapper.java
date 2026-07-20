package com.intavern.quota.persistence;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface QuotaGovernanceMapper {

  int insertPlanIfAbsent(
    @Param("id") String id,
    @Param("code") String code,
    @Param("name") String name,
    @Param("dailyTurnLimit") int dailyTurnLimit,
    @Param("dailyTokenLimit") int dailyTokenLimit,
    @Param("maxCharacterCount") int maxCharacterCount,
    @Param("maxActiveAdventureCount") int maxActiveAdventureCount,
    @Param("canUploadCustomWorld") boolean canUploadCustomWorld,
    @Param("now") Instant now
  );

  String lockPlanByCode(@Param("code") String code);

  String lockPlanForRevision(@Param("revisionId") String revisionId);

  int nextRevisionNo(@Param("quotaPlanId") String quotaPlanId);

  void insertRevision(
    @Param("revisionId") String revisionId,
    @Param("quotaPlanId") String quotaPlanId,
    @Param("revisionNo") int revisionNo,
    @Param("dailyTurnLimit") int dailyTurnLimit,
    @Param("dailyTokenLimit") int dailyTokenLimit,
    @Param("maxCharacterCount") int maxCharacterCount,
    @Param("maxActiveAdventureCount") int maxActiveAdventureCount,
    @Param("canUploadCustomWorld") boolean canUploadCustomWorld,
    @Param("eligibleModelProfileCodesJson") String eligibleModelProfileCodesJson,
    @Param("contentHash") String contentHash,
    @Param("now") Instant now
  );

  void insertLimit(
    @Param("id") String id,
    @Param("revisionId") String revisionId,
    @Param("metric") String metric,
    @Param("windowUnit") String windowUnit,
    @Param("windowSize") int windowSize,
    @Param("limitAmount") long limitAmount,
    @Param("now") Instant now
  );

  QuotaPlanRevisionRow findRevision(@Param("revisionId") String revisionId);

  List<QuotaPlanRevisionRow> listRevisions();

  List<QuotaLimitRecord> listRevisionLimits(@Param("revisionId") String revisionId);

  int countModelProfiles(@Param("codes") List<String> codes);

  QuotaPlanRevisionRow findActiveSibling(
    @Param("quotaPlanId") String quotaPlanId,
    @Param("excludeRevisionId") String excludeRevisionId
  );

  int transitionRevision(
    @Param("revisionId") String revisionId,
    @Param("expected") String expected,
    @Param("next") String next,
    @Param("now") Instant now
  );

  String lockAccount(@Param("accountId") String accountId);

  List<QuotaAssignmentRow> listAssignments(@Param("accountId") String accountId);

  QuotaAssignmentRow findAssignmentAt(
    @Param("accountId") String accountId,
    @Param("effectiveAt") Instant effectiveAt
  );

  int countAssignmentsOverlapping(
    @Param("accountId") String accountId,
    @Param("effectiveFrom") Instant effectiveFrom,
    @Param("effectiveTo") Instant effectiveTo
  );

  int countAssignmentsStartingAtOrAfter(
    @Param("accountId") String accountId,
    @Param("effectiveFrom") Instant effectiveFrom
  );

  int endAssignment(
    @Param("assignmentId") String assignmentId,
    @Param("effectiveTo") Instant effectiveTo,
    @Param("now") Instant now
  );

  void insertAssignment(
    @Param("id") String id,
    @Param("accountId") String accountId,
    @Param("quotaPlanId") String quotaPlanId,
    @Param("revisionId") String revisionId,
    @Param("assignedByAccountId") String assignedByAccountId,
    @Param("effectiveFrom") Instant effectiveFrom,
    @Param("effectiveTo") Instant effectiveTo,
    @Param("now") Instant now
  );

  void insertAudit(
    @Param("id") String id,
    @Param("actorAccountId") String actorAccountId,
    @Param("action") String action,
    @Param("targetType") String targetType,
    @Param("targetId") String targetId,
    @Param("requestId") String requestId,
    @Param("detailJson") String detailJson,
    @Param("createdAt") Instant createdAt
  );
}
