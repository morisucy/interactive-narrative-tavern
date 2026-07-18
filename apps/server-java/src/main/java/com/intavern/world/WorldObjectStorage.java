package com.intavern.world;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.config.AppProperties;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class WorldObjectStorage {

  public static final int MAX_UPLOAD_BYTES = 1_048_576;

  private final MinioClient minio;
  private final AppProperties properties;

  public WorldObjectStorage(MinioClient minio, AppProperties properties) {
    this.minio = minio;
    this.properties = properties;
  }

  public StoredWorldSource store(String accountId, String originalName, String mimeType, byte[] content) {
    if (content.length == 0 || content.length > MAX_UPLOAD_BYTES) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED, Map.of(
        "field", "file", "reason", "File size must be between 1 byte and 1 MiB"
      ));
    }
    String objectKey = "custom-worlds/" + accountId + "/" + UUID.randomUUID() + "/source";
    try {
      String bucket = properties.minio().bucket();
      if (!minio.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
        minio.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
      }
      minio.putObject(PutObjectArgs.builder()
        .bucket(bucket)
        .object(objectKey)
        .stream(new ByteArrayInputStream(content), content.length, -1)
        .contentType(mimeType)
        .build());
      return new StoredWorldSource(
        UUID.randomUUID().toString(), bucket, objectKey, safeName(originalName), mimeType,
        content.length, checksum(content)
      );
    } catch (Exception exception) {
      throw new BusinessException(ErrorCode.CAPABILITY_UNAVAILABLE, Map.of(
        "capability", "custom-world.file-upload", "retryable", true
      ));
    }
  }

  public void delete(StoredWorldSource source) {
    if (source == null) return;
    try {
      minio.removeObject(RemoveObjectArgs.builder().bucket(source.bucket()).object(source.objectKey()).build());
    } catch (Exception ignored) {
      // Cleanup is best effort; an operational sweeper can retry the object deletion.
    }
  }

  private String safeName(String value) {
    if (value == null || value.isBlank()) return "world.txt";
    String leaf = value.replace('\\', '/');
    leaf = leaf.substring(leaf.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9._-]", "_");
    return leaf.isBlank() ? "world.txt" : leaf.substring(0, Math.min(leaf.length(), 180));
  }

  public String checksum(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (Exception exception) {
      throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
  }

  public record StoredWorldSource(
    String assetId,
    String bucket,
    String objectKey,
    String originalFileName,
    String mimeType,
    int sizeBytes,
    String checksum
  ) {
  }
}
