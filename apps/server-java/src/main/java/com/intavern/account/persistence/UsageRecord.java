package com.intavern.account.persistence;

import java.time.LocalDate;

public record UsageRecord(
  int turnCount,
  int promptTokens,
  int completionTokens,
  LocalDate date
) {
}
