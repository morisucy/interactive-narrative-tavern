package com.intavern.auth.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuthMapper {

  Optional<AuthUserRecord> findUserByEmail(@Param("email") String email);

  Optional<AuthUserRecord> findUserById(@Param("userId") String userId);

  void insertRegisteredUser(AuthRegistrationInsert registration);

  void insertRegisteredProfile(AuthRegistrationInsert registration);

  void insertRegisteredAuthProvider(AuthRegistrationInsert registration);

  void assignRegisteredUserRole(@Param("userId") String userId, @Param("assignedAt") Instant assignedAt);

  void assignRegisteredUserQuota(@Param("userId") String userId, @Param("assignedAt") Instant assignedAt);

  void assignRegisteredQuotaPlan(@Param("userId") String userId, @Param("assignedAt") Instant assignedAt);

  void assignRegisteredDefaultFeatures(@Param("userId") String userId, @Param("assignedAt") Instant assignedAt);

  Optional<AuthSessionRecord> findSessionByAccessTokenHash(@Param("sessionTokenHash") String sessionTokenHash);

  Optional<AuthSessionRecord> findSessionByRefreshTokenHash(@Param("refreshTokenHash") String refreshTokenHash);

  void insertSession(AuthSessionInsert session);

  void rotateSession(AuthSessionRotate session);

  void revokeSession(@Param("id") String id, @Param("lastActiveAt") Instant lastActiveAt);

  void touchSession(@Param("id") String id, @Param("lastActiveAt") Instant lastActiveAt);

  List<String> findRoleCodesByUserId(@Param("userId") String userId);

  List<String> findPermissionCodesByUserId(@Param("userId") String userId);

  List<FeatureFlagRecord> findFeatureFlagsByUserId(@Param("userId") String userId);

  Optional<QuotaPlanRecord> findCurrentQuotaByUserId(
    @Param("userId") String userId,
    @Param("evaluatedAt") Instant evaluatedAt
  );

  List<AdminMenuRecord> findVisibleMenus();
}
