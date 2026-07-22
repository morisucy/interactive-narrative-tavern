package com.intavern.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Set;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ProductionSafetyValidator implements ApplicationRunner {

  private static final long MAX_PRODUCTION_ACCESS_TOKEN_TTL_SECONDS = 15 * 60;
  private static final Set<String> PRODUCTION_LIKE_PROFILES = Set.of("production", "prod", "staging");
  private static final Set<String> LOCAL_TEST_PROFILES = Set.of("local", "test");

  private final Environment environment;
  private final AppProperties appProperties;
  private final EmailVerificationProperties emailVerification;
  private final LocalFixtureProperties fixtures;
  private final TestConsoleProperties testConsole;
  private final MailProperties mail;

  public ProductionSafetyValidator(
    Environment environment,
    AppProperties appProperties,
    EmailVerificationProperties emailVerification,
    LocalFixtureProperties fixtures,
    TestConsoleProperties testConsole,
    MailProperties mail
  ) {
    this.environment = environment;
    this.appProperties = appProperties;
    this.emailVerification = emailVerification;
    this.fixtures = fixtures;
    this.testConsole = testConsole;
    this.mail = mail;
  }

  @Override
  public void run(ApplicationArguments args) {
    String[] activeProfiles = environment.getActiveProfiles();
    boolean productionLike = Arrays.stream(activeProfiles)
      .anyMatch(PRODUCTION_LIKE_PROFILES::contains);
    boolean nonProductionControlsEnabled = emailVerification.bypassEnabled() || fixtures.enabled();
    if (productionLike && testConsole.enabled()) {
      throw new IllegalStateException("Production-like profile forbids Test Console and non-production controls");
    }
    if (productionLike && nonProductionControlsEnabled) {
      throw new IllegalStateException(
        "Production-like profile forbids email verification bypass and local fixtures"
      );
    }
    boolean localOrTest = Arrays.stream(activeProfiles).anyMatch(LOCAL_TEST_PROFILES::contains);
    if (nonProductionControlsEnabled && !localOrTest) {
      throw new IllegalStateException(
        "Email verification bypass and local fixtures require a local or test profile"
      );
    }
    if (nonProductionControlsEnabled && !testConsole.enabled()) {
      throw new IllegalStateException("Non-production controls require the Test Console startup gate");
    }
    if (testConsole.enabled() && !localOrTest) {
      throw new IllegalStateException("Test Console requires a local or test profile");
    }
    if (productionLike && !appProperties.cookie().secure()) {
      throw new IllegalStateException("Production-like profile requires Secure authentication cookies");
    }
    if (productionLike && (
      appProperties.auth().accessTokenTtlSeconds() <= 0
        || appProperties.auth().accessTokenTtlSeconds() > MAX_PRODUCTION_ACCESS_TOKEN_TTL_SECONDS
    )) {
      throw new IllegalStateException(
        "Production-like profile requires access tokens to expire within 15 minutes"
      );
    }
    if (productionLike && mail.enabled() && !isHttpsOrigin(appProperties.frontendUrl())) {
      throw new IllegalStateException(
        "Production-like mail delivery requires FRONTEND_URL to be an HTTPS origin"
      );
    }
    if (productionLike && mail.enabled() && (mail.smtp() == null || !mail.smtp().starttls())) {
      throw new IllegalStateException(
        "Production-like mail delivery requires SMTP STARTTLS"
      );
    }
  }

  private static boolean isHttpsOrigin(String value) {
    if (value == null || value.isBlank() || !value.equals(value.trim())) {
      return false;
    }
    try {
      URI uri = new URI(value).parseServerAuthority();
      String rawPath = uri.getRawPath();
      return !uri.isOpaque()
        && "https".equalsIgnoreCase(uri.getScheme())
        && uri.getHost() != null
        && !uri.getHost().isBlank()
        && uri.getRawUserInfo() == null
        && uri.getRawQuery() == null
        && uri.getRawFragment() == null
        && (rawPath == null || rawPath.isEmpty() || "/".equals(rawPath))
        && uri.getPort() <= 65_535;
    } catch (URISyntaxException exception) {
      return false;
    }
  }
}
