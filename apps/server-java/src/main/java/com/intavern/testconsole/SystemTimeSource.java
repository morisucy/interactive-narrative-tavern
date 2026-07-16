package com.intavern.testconsole;

import java.time.Instant;

@FunctionalInterface
public interface SystemTimeSource {
  Instant instant();
}
