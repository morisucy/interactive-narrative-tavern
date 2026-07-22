package com.intavern.auth.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuthMapper {

  Optional<AuthAccountRecord> findAccountByEmail(@Param("email") String email);

  Optional<AuthAccountRecord> findAccountByEmailForUpdate(@Param("email") String email);

  Optional<AuthAccountRecord> findAccountById(@Param("accountId") String accountId);

  Optional<AuthAccountRecord> findAccountByIdForUpdate(@Param("accountId") String accountId);

  int insertRegisteredAccount(AuthRegistrationInsert registration);

  void insertRegisteredProfile(AuthRegistrationInsert registration);

  void insertRegisteredAuthProvider(AuthRegistrationInsert registration);

  void assignRegisteredAccountRole(@Param("accountId") String accountId, @Param("assignedAt") Instant assignedAt);

  int assignRegisteredQuotaPlan(@Param("accountId") String accountId, @Param("assignedAt") Instant assignedAt);

  void assignRegisteredDefaultFeatures(@Param("accountId") String accountId, @Param("assignedAt") Instant assignedAt);

  void insertVerificationToken(AccountVerificationTokenInsert token);

  void insertVerificationMailDelivery(VerificationMailDeliveryInsert delivery);

  Optional<VerificationMailDeliveryRecord> findLatestVerificationMailDelivery(
    @Param("accountId") String accountId
  );

  List<VerificationMailDeliveryRecord> listVerificationMailDeliveries(@Param("accountId") String accountId);

  void insertAccountAudit(
    @Param("id") String id,
    @Param("actorAccountId") String actorAccountId,
    @Param("action") String action,
    @Param("targetAccountId") String targetAccountId,
    @Param("requestId") String requestId,
    @Param("outcome") String outcome,
    @Param("createdAt") Instant createdAt
  );

  int markVerificationMailDeliverySent(
    @Param("deliveryId") String deliveryId,
    @Param("attemptedAt") Instant attemptedAt
  );

  int markVerificationMailDeliveryFailed(
    @Param("deliveryId") String deliveryId,
    @Param("errorCode") String errorCode,
    @Param("attemptedAt") Instant attemptedAt
  );

  int invalidateUnusedVerificationTokens(
    @Param("accountId") String accountId,
    @Param("invalidatedAt") Instant invalidatedAt
  );

  List<String> lockUnusedVerificationTokens(@Param("accountId") String accountId);

  Optional<AccountVerificationTokenRecord> findVerificationTokenForUpdate(@Param("tokenHash") String tokenHash);

  void consumeVerificationToken(@Param("id") String id, @Param("usedAt") Instant usedAt);

  void activateVerifiedAccount(@Param("accountId") String accountId, @Param("verifiedAt") Instant verifiedAt);

  Optional<AuthSessionRecord> findSessionByAccessTokenHash(@Param("sessionTokenHash") String sessionTokenHash);

  Optional<AuthSessionRecord> findSessionByRefreshTokenHash(@Param("refreshTokenHash") String refreshTokenHash);

  Optional<AuthSessionRecord> findSessionByRefreshTokenHashForUpdate(@Param("refreshTokenHash") String refreshTokenHash);

  void insertSession(AuthSessionInsert session);

  void rotateSession(AuthSessionRotate session);

  void revokeSession(@Param("id") String id, @Param("lastActiveAt") Instant lastActiveAt);

  void touchSession(@Param("id") String id, @Param("lastActiveAt") Instant lastActiveAt);

  List<String> findRoleCodesByAccountId(@Param("accountId") String accountId);

  List<String> findPermissionCodesByAccountId(@Param("accountId") String accountId);

  List<FeatureFlagRecord> findFeatureFlagsByAccountId(@Param("accountId") String accountId);

  Optional<QuotaPlanRecord> findCurrentQuotaByAccountId(
    @Param("accountId") String accountId,
    @Param("evaluatedAt") Instant evaluatedAt
  );

  List<ClientMenuRecord> findVisibleMenus(@Param("accountId") String accountId);
}
