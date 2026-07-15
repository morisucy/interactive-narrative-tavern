package com.intavern.user.persistence;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface UserMapper {

  UserProfileRecord findProfileByUserId(@Param("userId") String userId);

  void updateUserNickname(
    @Param("userId") String userId,
    @Param("nickname") String nickname,
    @Param("updatedAt") Instant updatedAt
  );

  void upsertProfile(
    @Param("userId") String userId,
    @Param("displayName") String displayName,
    @Param("locale") String locale,
    @Param("timezone") String timezone,
    @Param("updatedAt") Instant updatedAt
  );

  UsageRecord findTodayUsage(@Param("userId") String userId, @Param("usageDate") LocalDate usageDate);

  long countSaves(@Param("userId") String userId);

  List<SaveSummaryRecord> listSaves(@Param("userId") String userId, @Param("limit") int limit, @Param("offset") int offset);
}
