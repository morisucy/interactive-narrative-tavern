package com.intavern.world.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface WorldMapper {

  Optional<EligibleWorldModelRecord> findEligibleModel(
    @Param("accountId") String accountId,
    @Param("modelProfileCode") String modelProfileCode,
    @Param("now") Instant now
  );

  int countOwnedAssetByChecksum(
    @Param("accountId") String accountId,
    @Param("checksum") String checksum
  );

  void insertAsset(
    @Param("id") String id,
    @Param("accountId") String accountId,
    @Param("bucket") String bucket,
    @Param("objectKey") String objectKey,
    @Param("originalFileName") String originalFileName,
    @Param("mimeType") String mimeType,
    @Param("sizeBytes") int sizeBytes,
    @Param("checksum") String checksum,
    @Param("now") Instant now
  );

  void insertUpload(
    @Param("id") String id,
    @Param("accountId") String accountId,
    @Param("commandId") String commandId,
    @Param("sourceAssetId") String sourceAssetId,
    @Param("sourceText") String sourceText,
    @Param("now") Instant now
  );

  void failUpload(
    @Param("id") String id,
    @Param("accountId") String accountId,
    @Param("failureReason") String failureReason,
    @Param("now") Instant now
  );

  void completeUpload(
    @Param("id") String id,
    @Param("accountId") String accountId,
    @Param("manifestJson") String manifestJson,
    @Param("contentHash") String contentHash,
    @Param("worldId") String worldId,
    @Param("worldRevisionId") String worldRevisionId,
    @Param("now") Instant now
  );

  Optional<CustomWorldUploadRecord> findOwnedUpload(
    @Param("accountId") String accountId,
    @Param("uploadId") String uploadId
  );

  Optional<CustomWorldUploadRecord> findOwnedUploadByCommand(
    @Param("accountId") String accountId,
    @Param("commandId") String commandId
  );

  Optional<WorldRecord> findOwnedWorldForUpdate(
    @Param("accountId") String accountId,
    @Param("worldId") String worldId
  );

  Optional<WorldRevisionRecord> findRevisionByHash(
    @Param("accountId") String accountId,
    @Param("worldId") String worldId,
    @Param("contentHash") String contentHash
  );

  int nextRevisionNo(@Param("worldId") String worldId);

  int retireActiveRevisions(@Param("worldId") String worldId, @Param("now") Instant now);

  void insertWorld(
    @Param("id") String id,
    @Param("code") String code,
    @Param("name") String name,
    @Param("accountId") String accountId,
    @Param("now") Instant now
  );

  void insertRevision(
    @Param("id") String id,
    @Param("worldId") String worldId,
    @Param("revisionNo") int revisionNo,
    @Param("lifecycle") String lifecycle,
    @Param("contentHash") String contentHash,
    @Param("manifestJson") String manifestJson,
    @Param("now") Instant now
  );

  void insertSafetyAssessment(
    @Param("worldRevisionId") String worldRevisionId,
    @Param("status") String status,
    @Param("reasonCodesJson") String reasonCodesJson,
    @Param("now") Instant now
  );

  Optional<WorldRevisionRecord> findOwnedRevision(
    @Param("accountId") String accountId,
    @Param("worldRevisionId") String worldRevisionId
  );

  List<WorldRevisionRecord> listOwnedRevisions(@Param("accountId") String accountId);
}
