package com.intavern.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.intavern.TavernServerApplication;
import com.intavern.generation.NarrativeModelClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

class ProductionSafetyStartupTest {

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

}
