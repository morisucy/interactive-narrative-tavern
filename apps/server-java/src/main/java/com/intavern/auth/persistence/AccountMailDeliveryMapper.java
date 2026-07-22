package com.intavern.auth.persistence;

import java.time.Instant;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AccountMailDeliveryMapper {

  int markSent(
    @Param("deliveryId") String deliveryId,
    @Param("attemptedAt") Instant attemptedAt
  );

  int markFailure(
    @Param("deliveryId") String deliveryId,
    @Param("status") String status,
    @Param("failureClass") String failureClass,
    @Param("errorCode") String errorCode,
    @Param("attemptedAt") Instant attemptedAt
  );

  Optional<VerificationMailDeliveryRecord> findById(@Param("deliveryId") String deliveryId);
}
