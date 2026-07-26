package com.intavern.common.persistence;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** Canonicalizes application timestamps to the precision used by PostgreSQL TIMESTAMP(3). */
public final class DatabaseTime {

  private DatabaseTime() {
  }

  public static Instant atMillisecondPrecision(Instant value) {
    return Objects.requireNonNull(value, "value").truncatedTo(ChronoUnit.MILLIS);
  }
}
