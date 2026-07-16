package com.intavern.security;

import java.time.Instant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface StepUpMapper {

  @Select("""
    SELECT "stepUpAuthenticatedAt"
    FROM "AuthSession"
    WHERE "id" = #{sessionId} AND "status" = 'ACTIVE'
    """)
  Instant findStepUpAuthenticatedAt(@Param("sessionId") String sessionId);
}
