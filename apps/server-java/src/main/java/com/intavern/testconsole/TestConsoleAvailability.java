package com.intavern.testconsole;

import com.intavern.config.TestConsoleProperties;
import java.util.Arrays;
import java.util.Set;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class TestConsoleAvailability {

  private static final Set<String> LOCAL_TEST_PROFILES = Set.of("local", "test");

  private final Environment environment;
  private final TestConsoleProperties properties;

  public TestConsoleAvailability(Environment environment, TestConsoleProperties properties) {
    this.environment = environment;
    this.properties = properties;
  }

  public boolean available() {
    return properties.enabled()
      && Arrays.stream(environment.getActiveProfiles()).anyMatch(LOCAL_TEST_PROFILES::contains);
  }
}
