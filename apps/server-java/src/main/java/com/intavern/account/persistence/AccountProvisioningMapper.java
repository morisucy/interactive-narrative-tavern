package com.intavern.account.persistence;

import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AccountProvisioningMapper {

  int countByEmail(@Param("email") String email);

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
}
