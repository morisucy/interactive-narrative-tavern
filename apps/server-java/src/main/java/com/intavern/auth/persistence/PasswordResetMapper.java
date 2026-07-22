package com.intavern.auth.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PasswordResetMapper {

  Optional<PasswordResetAccountRecord> findAccountByEmail(@Param("email") String email);

  Optional<PasswordResetAccountRecord> findAccountByIdForUpdate(@Param("accountId") String accountId);

  List<String> lockLiveTokens(@Param("accountId") String accountId);

  Optional<VerificationMailDeliveryRecord> findLatestDelivery(@Param("accountId") String accountId);

  int invalidateLiveTokens(@Param("accountId") String accountId, @Param("invalidatedAt") Instant invalidatedAt);

  void insertToken(PasswordResetTokenInsert token);

  void insertDelivery(PasswordResetDeliveryInsert delivery);

  Optional<VerificationMailDeliveryRecord> findDeliveryById(@Param("deliveryId") String deliveryId);

  Optional<PasswordResetTokenRecord> findToken(@Param("tokenHash") String tokenHash);

  Optional<PasswordResetTokenRecord> findTokenForUpdate(@Param("tokenHash") String tokenHash);

  int consumeToken(@Param("tokenId") String tokenId, @Param("usedAt") Instant usedAt);

  int updatePassword(
    @Param("accountId") String accountId,
    @Param("passwordHash") String passwordHash,
    @Param("updatedAt") Instant updatedAt
  );

  int revokeActiveSessions(@Param("accountId") String accountId, @Param("revokedAt") Instant revokedAt);

  int markDeliverySent(@Param("deliveryId") String deliveryId, @Param("attemptedAt") Instant attemptedAt);

  int markDeliveryFailed(
    @Param("deliveryId") String deliveryId,
    @Param("errorCode") String errorCode,
    @Param("attemptedAt") Instant attemptedAt
  );

  void insertAudit(
    @Param("id") String id,
    @Param("action") String action,
    @Param("accountId") String accountId,
    @Param("requestId") String requestId,
    @Param("outcome") String outcome,
    @Param("createdAt") Instant createdAt
  );
}
