package com.intavern.account.persistence;

import java.time.Instant;
import java.time.LocalDate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AccountMapper {

  AccountProfileRecord findProfileByAccountId(@Param("accountId") String accountId);

  void updateAccountNickname(
    @Param("accountId") String accountId,
    @Param("nickname") String nickname,
    @Param("updatedAt") Instant updatedAt
  );

  void upsertProfile(
    @Param("accountId") String accountId,
    @Param("displayName") String displayName,
    @Param("locale") String locale,
    @Param("timezone") String timezone,
    @Param("updatedAt") Instant updatedAt
  );

  UsageRecord findTodayUsage(@Param("accountId") String accountId, @Param("usageDate") LocalDate usageDate);
}
