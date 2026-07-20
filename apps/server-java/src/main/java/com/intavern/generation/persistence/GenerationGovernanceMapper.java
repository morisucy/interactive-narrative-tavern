package com.intavern.generation.persistence;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface GenerationGovernanceMapper {

  int insertModelProfileIfAbsent(
    @Param("id") String id,
    @Param("code") String code,
    @Param("name") String name,
    @Param("now") Instant now
  );

  String lockModelProfileByCode(@Param("code") String code);

  String lockModelProfileForRevision(@Param("revisionId") String revisionId);

  int nextModelProfileRevisionNo(@Param("modelProfileId") String modelProfileId);

  void insertModelProfileRevision(
    @Param("revisionId") String revisionId,
    @Param("modelProfileId") String modelProfileId,
    @Param("revisionNo") int revisionNo,
    @Param("capabilityTier") String capabilityTier,
    @Param("outputContract") String outputContract,
    @Param("providerRouteCodesJson") String providerRouteCodesJson,
    @Param("maxTokensPerAttempt") int maxTokensPerAttempt,
    @Param("contentHash") String contentHash,
    @Param("now") Instant now
  );

  ModelProfileRevisionRow findModelProfileRevision(@Param("revisionId") String revisionId);

  List<ModelProfileRevisionRow> listModelProfileRevisions();

  ModelProfileRevisionRow findActiveModelProfileSibling(
    @Param("modelProfileId") String modelProfileId,
    @Param("excludeRevisionId") String excludeRevisionId
  );

  int transitionModelProfileRevision(
    @Param("revisionId") String revisionId,
    @Param("expected") String expected,
    @Param("next") String next,
    @Param("now") Instant now
  );

  int insertGenerationPolicyIfAbsent(
    @Param("id") String id,
    @Param("code") String code,
    @Param("name") String name,
    @Param("now") Instant now
  );

  String lockGenerationPolicyByCode(@Param("code") String code);

  String lockGenerationPolicyForRelease(@Param("releaseId") String releaseId);

  int nextGenerationPolicyReleaseNo(@Param("generationPolicyId") String generationPolicyId);

  void insertGenerationPolicyRelease(
    @Param("releaseId") String releaseId,
    @Param("generationPolicyId") String generationPolicyId,
    @Param("releaseNo") int releaseNo,
    @Param("worldSchemaVersion") String worldSchemaVersion,
    @Param("outputContract") String outputContract,
    @Param("rulesJson") String rulesJson,
    @Param("contentHash") String contentHash,
    @Param("now") Instant now
  );

  GenerationPolicyReleaseRow findGenerationPolicyRelease(@Param("releaseId") String releaseId);

  List<GenerationPolicyReleaseRow> listGenerationPolicyReleases();

  GenerationPolicyReleaseRow findActiveGenerationPolicySibling(
    @Param("generationPolicyId") String generationPolicyId,
    @Param("excludeReleaseId") String excludeReleaseId
  );

  int transitionGenerationPolicyRelease(
    @Param("releaseId") String releaseId,
    @Param("expected") String expected,
    @Param("next") String next,
    @Param("now") Instant now
  );

  int countWorldRevisionsBySchemaVersion(@Param("schemaVersion") String schemaVersion);

  int countModelProfileRevisionsByOutputContract(@Param("outputContract") String outputContract);

  List<GenerationAttemptDiagnosticsRow> listAttemptDiagnostics(@Param("limit") int limit);

  List<ProviderRequestDiagnosticsRow> listProviderRequestDiagnostics(
    @Param("attemptIds") List<String> attemptIds
  );

  List<ProviderRouteStatsRow> listProviderRouteStats(@Param("since") Instant since);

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
