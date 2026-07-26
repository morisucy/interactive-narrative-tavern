package com.intavern.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.intavern.TavernServerApplication;
import com.intavern.generation.NarrativeModelClient;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.mock.env.MockEnvironment;

class ProductionSafetyStartupTest {

  private static final String PRODUCTION_PAYLOAD_KEY =
    "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
  private static final String PREVIOUS_PRODUCTION_PAYLOAD_KEY =
    "YWJjZGVmMDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODk=";
  private static final String LOCAL_PAYLOAD_KEY =
    "aW50YXZlcm4tbG9jYWwtbWFpbC1wYXlsb2FkLWtleSE=";

  @Test
  void disabledTestConsoleDoesNotRegisterTestModelClients() {
    try (var context = new SpringApplicationBuilder(TavernServerApplication.class)
      .web(WebApplicationType.NONE)
      .run(
        "--spring.profiles.active=local",
        "--spring.datasource.url=jdbc:h2:mem:no-test-model-client;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "--spring.datasource.driver-class-name=org.h2.Driver",
        "--spring.datasource.username=sa",
        "--spring.datasource.password=",
        "--spring.flyway.locations=classpath:db/test-empty",
        "--intavern.reference-data.import-enabled=false",
        "--intavern.test-console.enabled=false"
      )) {
      assertThat(context.getBeansOfType(NarrativeModelClient.class)).isEmpty();
    }
  }

  @Test
  void productionLikeProfileRejectsTheTestConsoleGate() {
    assertThatThrownBy(() -> new SpringApplicationBuilder(TavernServerApplication.class)
      .web(WebApplicationType.NONE)
      .run(
        "--spring.profiles.active=production",
        "--spring.datasource.url=jdbc:h2:mem:production-test-console;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "--spring.datasource.driver-class-name=org.h2.Driver",
        "--spring.datasource.username=sa",
        "--spring.datasource.password=",
        "--spring.flyway.locations=classpath:db/test-empty",
        "--intavern.reference-data.import-enabled=false",
        "--intavern.cookie.secure=true",
        "--intavern.test-console.enabled=true"
      )
      .close())
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Production-like profile forbids Test Console and non-production controls");
  }

  @Test
  void emailBypassRequiresTheExplicitTestConsoleGate() {
    assertThatThrownBy(() -> new SpringApplicationBuilder(TavernServerApplication.class)
      .web(WebApplicationType.NONE)
      .run(
        "--spring.profiles.active=local",
        "--spring.datasource.url=jdbc:h2:mem:local-test-console-gate;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "--spring.datasource.driver-class-name=org.h2.Driver",
        "--spring.datasource.username=sa",
        "--spring.datasource.password=",
        "--spring.flyway.locations=classpath:db/test-empty",
        "--intavern.reference-data.import-enabled=false",
        "--intavern.email-verification.bypass-enabled=true",
        "--intavern.test-console.enabled=false"
      )
      .close())
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Non-production controls require the Test Console startup gate");
  }

  @Test
  void productionLikeProfileRejectsEmailVerificationBypass() {
    assertThatThrownBy(() -> new SpringApplicationBuilder(TavernServerApplication.class)
      .web(WebApplicationType.NONE)
      .run(
        "--spring.profiles.active=production",
        "--spring.datasource.url=jdbc:h2:mem:production-safety;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "--spring.datasource.driver-class-name=org.h2.Driver",
        "--spring.datasource.username=sa",
        "--spring.datasource.password=",
        "--spring.flyway.locations=classpath:db/test-empty",
        "--intavern.email-verification.bypass-enabled=true"
      )
      .close())
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Production-like profile forbids email verification bypass and local fixtures");
  }

  @Test
  void productionLikeProfileRejectsAnInsecureRefreshCookie() {
    assertThatThrownBy(() -> new SpringApplicationBuilder(TavernServerApplication.class)
      .web(WebApplicationType.NONE)
      .run(
        "--spring.profiles.active=production",
        "--spring.datasource.url=jdbc:h2:mem:production-cookie-safety;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "--spring.datasource.driver-class-name=org.h2.Driver",
        "--spring.datasource.username=sa",
        "--spring.datasource.password=",
        "--spring.flyway.locations=classpath:db/test-empty",
        "--intavern.cookie.secure=false"
      )
      .close())
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Production-like profile requires Secure authentication cookies");
  }

  @Test
  void productionLikeProfileRejectsALongLivedAccessToken() {
    assertThatThrownBy(() -> new SpringApplicationBuilder(TavernServerApplication.class)
      .web(WebApplicationType.NONE)
      .run(
        "--spring.profiles.active=production",
        "--spring.datasource.url=jdbc:h2:mem:production-token-safety;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "--spring.datasource.driver-class-name=org.h2.Driver",
        "--spring.datasource.username=sa",
        "--spring.datasource.password=",
        "--spring.flyway.locations=classpath:db/test-empty",
        "--intavern.cookie.secure=true",
        "--intavern.auth.access-token-ttl-seconds=3600"
      )
      .close())
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Production-like profile requires access tokens to expire within 15 minutes");
  }

  @Test
  void unknownProfileRejectsEmailVerificationBypass() {
    assertThatThrownBy(() -> new SpringApplicationBuilder(TavernServerApplication.class)
      .web(WebApplicationType.NONE)
      .run(
        "--spring.profiles.active=development",
        "--spring.datasource.url=jdbc:h2:mem:unknown-profile-safety;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "--spring.datasource.driver-class-name=org.h2.Driver",
        "--spring.datasource.username=sa",
        "--spring.datasource.password=",
        "--spring.flyway.locations=classpath:db/test-empty",
        "--intavern.email-verification.bypass-enabled=true",
        "--intavern.cookie.secure=true"
      )
      .close())
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Email verification bypass and local fixtures require a local or test profile");
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "http://play.example.com",
    "https://user@play.example.com",
    "https://play.example.com/worlds",
    "https://play.example.com?source=mail",
    "https://play.example.com#fragment"
  })
  void productionLikeMailRejectsFrontendUrlsThatAreNotHttpsOrigins(String frontendUrl) {
    ProductionSafetyValidator validator = productionMailValidator(frontendUrl, true);

    assertThatThrownBy(() -> validator.run(new DefaultApplicationArguments()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Production-like mail delivery requires FRONTEND_URL to be an HTTPS origin");
  }

  @Test
  void productionLikeMailRequiresStartTls() {
    ProductionSafetyValidator validator = productionMailValidator(
      "https://play.example.com",
      false
    );

    assertThatThrownBy(() -> validator.run(new DefaultApplicationArguments()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Production-like mail delivery requires SMTP STARTTLS");
  }

  @Test
  void productionLikeMailAcceptsSecureRootOriginsWithStartTls() {
    for (String frontendUrl : List.of("https://play.example.com", "https://play.example.com/")) {
      ProductionSafetyValidator validator = productionMailValidator(frontendUrl, true);

      assertThatCode(() -> validator.run(new DefaultApplicationArguments()))
        .doesNotThrowAnyException();
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"production", "prod", "staging"})
  void productionLikeProfilesRejectThePublishedLocalPayloadKeyEvenWhenMailIsDisabled(String profile) {
    ProductionSafetyValidator validator = productionValidator(
      profile,
      new AccountMailJobProperties("local-v1", "local-v1:" + LOCAL_PAYLOAD_KEY),
      false
    );

    assertThatThrownBy(() -> validator.run(new DefaultApplicationArguments()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Production-like profile requires deployment-managed Account mail payload encryption keys");
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "|",
    "prod-v1|",
    "prod-v1|prod-v1:not-base64",
    "prod-v1|prod-v1:c2hvcnQ=",
    "prod-v1|other-v1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
    "prod-v1|prod-v1:MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=,prod-v1:YWJjZGVmMDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODk="
  })
  void productionLikeProfilesRejectMissingOrInvalidPayloadKeyConfiguration(String candidate) {
    String[] parts = candidate.split("\\|", -1);
    ProductionSafetyValidator validator = productionValidator(
      "production",
      new AccountMailJobProperties(parts[0], parts[1]),
      false
    );

    assertThatThrownBy(() -> validator.run(new DefaultApplicationArguments()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Production-like profile requires deployment-managed Account mail payload encryption keys");
  }

  @Test
  void productionLikeProfileRejectsPublishedLocalKeyMaterialHiddenBehindAnotherKeyId() {
    ProductionSafetyValidator validator = productionValidator(
      "production",
      new AccountMailJobProperties("prod-v1", "prod-v1:" + LOCAL_PAYLOAD_KEY),
      false
    );

    assertThatThrownBy(() -> validator.run(new DefaultApplicationArguments()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Production-like profile requires deployment-managed Account mail payload encryption keys");
  }

  @Test
  void productionLikeProfileAcceptsAnActiveDeploymentKeyAndRetainedRotationKey() {
    ProductionSafetyValidator validator = productionValidator(
      "production",
      new AccountMailJobProperties(
        "prod-v2",
        "prod-v2:" + PRODUCTION_PAYLOAD_KEY + ",prod-v1:" + PREVIOUS_PRODUCTION_PAYLOAD_KEY
      ),
      false
    );

    assertThatCode(() -> validator.run(new DefaultApplicationArguments()))
      .doesNotThrowAnyException();
  }

  private ProductionSafetyValidator productionMailValidator(String frontendUrl, boolean starttls) {
    return productionValidator(
      "production",
      new AccountMailJobProperties("prod-v1", "prod-v1:" + PRODUCTION_PAYLOAD_KEY),
      true,
      frontendUrl,
      starttls
    );
  }

  private ProductionSafetyValidator productionValidator(
    String profile,
    AccountMailJobProperties accountMailJob,
    boolean mailEnabled
  ) {
    return productionValidator(
      profile,
      accountMailJob,
      mailEnabled,
      "https://play.example.com",
      true
    );
  }

  private ProductionSafetyValidator productionValidator(
    String profile,
    AccountMailJobProperties accountMailJob,
    boolean mailEnabled,
    String frontendUrl,
    boolean starttls
  ) {
    MockEnvironment environment = new MockEnvironment();
    environment.setActiveProfiles(profile);
    return new ProductionSafetyValidator(
      environment,
      appProperties(frontendUrl),
      new EmailVerificationProperties(false, 1_800, 60),
      new LocalFixtureProperties(false, "", "", ""),
      new TestConsoleProperties(false, 3_600, 3_600, List.of("api.example.com")),
      mailProperties(mailEnabled, starttls),
      accountMailJob
    );
  }

  private AppProperties appProperties(String frontendUrl) {
    return new AppProperties(
      frontendUrl,
      "https://admin.example.com",
      new AppProperties.MinioProperties(
        "https://storage.example.com",
        "access-key",
        "secret-key",
        "bucket"
      ),
      new AppProperties.AuthProperties(900, 604_800, 5, 900, 900, 5, 100, 900),
      new AppProperties.CookieProperties(true),
      new AppProperties.DevUserProperties("player@example.com", "Player"),
      new AppProperties.LlmProperties(
        "https://llm.example.com",
        "test-key",
        "test-model",
        1,
        5_000,
        "http://localhost:11434"
      )
    );
  }

  private MailProperties mailProperties(boolean enabled, boolean starttls) {
    return new MailProperties(
      enabled,
      "no-reply@example.com",
      "Interactive Tavern",
      new MailProperties.Smtp(
        "smtp.example.com",
        587,
        "smtp-user",
        "smtp-password",
        true,
        starttls,
        2_000,
        3_000,
        4_000
      )
    );
  }

}
