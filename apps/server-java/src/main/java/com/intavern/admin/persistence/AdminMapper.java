package com.intavern.admin.persistence;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AdminMapper {

  long countUsers();

  List<AdminUserRecord> listUsers(@Param("limit") int limit, @Param("offset") int offset);

  AdminUserRecord findUserById(@Param("userId") String userId);

  long countAdmins();

  void updateUserRole(
    @Param("userId") String userId,
    @Param("role") String role,
    @Param("updatedAt") Instant updatedAt
  );

  long countSessions();

  List<AdminSessionRecord> listSessions(@Param("limit") int limit, @Param("offset") int offset);

  boolean sessionExists(@Param("sessionId") String sessionId);

  void deleteSession(@Param("sessionId") String sessionId);
}
