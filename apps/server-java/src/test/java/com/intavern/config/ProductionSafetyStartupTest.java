package com.intavern.config;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.intavern.TavernServerApplication;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

class ProductionSafetyStartupTest {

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
