package com.intavern.reference.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReferenceDataMapper {

  void upsertOfficialWorld(
    @Param("id") String id,
    @Param("code") String code,
    @Param("name") String name,
    @Param("now") Instant now
  );

  Optional<ConfigurationRevisionRecord> findWorldRevision(
    @Param("worldId") String worldId,
    @Param("revisionNo") int revisionNo
  );

  void insertWorldRevision(
    @Param("id") String id,
    @Param("worldId") String worldId,
    @Param("revisionNo") int revisionNo,
    @Param("schemaVersion") String schemaVersion,
    @Param("contentHash") String contentHash,
    @Param("manifestJson") String manifestJson,
    @Param("now") Instant now
  );

  void upsertOfficialSafetyAssessment(
    @Param("worldRevisionId") String worldRevisionId,
    @Param("status") String status,
    @Param("reasonCodesJson") String reasonCodesJson,
    @Param("now") Instant now
  );

  void ensureOfficialPublicationApproval(
    @Param("worldRevisionId") String worldRevisionId,
    @Param("now") Instant now
  );

  List<ConfigurationRevisionRecord> listRevisions();

  Optional<ConfigurationRevisionRecord> findRevision(
    @Param("kind") String kind,
    @Param("id") String id
  );

  Optional<ConfigurationValidationRecord> findValidationRecord(
    @Param("kind") String kind,
    @Param("id") String id
  );

  int updateLifecycle(
    @Param("kind") String kind,
    @Param("id") String id,
    @Param("expected") String expected,
    @Param("next") String next,
    @Param("now") Instant now
  );

  int countWorldRevisionsBySchemaVersion(@Param("schemaVersion") String schemaVersion);

  int countModelProfileRevisionsByOutputContract(@Param("outputContract") String outputContract);

  int countModelProfilesByCodes(@Param("codes") List<String> codes);

  int countRequiredQuotaLimits(@Param("quotaPlanRevisionId") String quotaPlanRevisionId);

  void insertAudit(
    @Param("id") String id,
    @Param("operatorUserId") String operatorUserId,
    @Param("action") String action,
    @Param("targetType") String targetType,
    @Param("targetId") String targetId,
    @Param("requestId") String requestId,
    @Param("detailJson") String detailJson,
    @Param("createdAt") Instant createdAt
  );

  Optional<ActiveWorldRevisionRecord> findActiveWorld(@Param("code") String code);

  Optional<ActiveModelProfileRevisionRecord> findActiveModelProfile(@Param("code") String code);

  Optional<ActiveGenerationPolicyReleaseRecord> findCompatibleActivePolicy(
    @Param("worldSchemaVersion") String worldSchemaVersion,
    @Param("outputContract") String outputContract
  );

  Optional<ActiveQuotaPlanRevisionRecord> findActiveQuotaPlan(@Param("code") String code);
}
