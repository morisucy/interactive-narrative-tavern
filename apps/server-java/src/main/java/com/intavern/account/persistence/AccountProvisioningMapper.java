package com.intavern.account.persistence;

import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AccountProvisioningMapper {

  int countByEmail(@Param("email") String email);

  String findIdByEmail(@Param("email") String email);

  String findEmailById(@Param("accountId") String accountId);

  int countAdminAssignments();

  void insertAccount(AccountProvisioningInsert account);

  void insertProfile(AccountProvisioningInsert account);

  void insertLocalAuthProvider(AccountProvisioningInsert account);

  void assignRole(
    @Param("accountId") String accountId,
    @Param("roleCode") String roleCode,
    @Param("assignedAt") Instant assignedAt
  );

  void assignQuotaPlan(
    @Param("accountId") String accountId,
    @Param("quotaPlanCode") String quotaPlanCode,
    @Param("assignedAt") Instant assignedAt
  );

  void enableFeature(
    @Param("accountId") String accountId,
    @Param("featureCode") String featureCode,
    @Param("assignedAt") Instant assignedAt
  );

  void resetFixtureAccount(
    @Param("accountId") String accountId,
    @Param("nickname") String nickname,
    @Param("passwordHash") String passwordHash,
    @Param("resetAt") Instant resetAt
  );

  void resetFixtureProfile(
    @Param("accountId") String accountId,
    @Param("nickname") String nickname,
    @Param("resetAt") Instant resetAt
  );

  void revokeSessions(
    @Param("accountId") String accountId,
    @Param("revokedAt") Instant revokedAt
  );

  void clearRoleAssignments(@Param("accountId") String accountId);

  void clearQuotaAssignments(@Param("accountId") String accountId);

  void clearFeatureAssignments(@Param("accountId") String accountId);
}
