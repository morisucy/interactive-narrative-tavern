package com.intavern;

import com.intavern.config.AppProperties;
import com.intavern.config.AdminBootstrapProperties;
import com.intavern.config.LocalFixtureProperties;
import com.intavern.config.EmailVerificationProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties({
  AppProperties.class,
  LocalFixtureProperties.class,
  AdminBootstrapProperties.class,
  EmailVerificationProperties.class
})
public class TavernServerApplication {

  public static void main(String[] args) {
    SpringApplication.run(TavernServerApplication.class, args);
  }
}
