package com.intavern.adventure;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "AdventureConflictResponse")
public record AdventureConflictResponse(
  String code,
  String message,
  AdventureConflictPayload data,
  String traceId,
  long timestamp
) {
}
