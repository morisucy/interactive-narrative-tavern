package com.intavern.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

  @Bean
  public OpenAPI intavernOpenAPI() {
    return new OpenAPI()
      .info(new Info()
        .title("Interactive Narrative Tavern API")
        .version("0.1.0")
        .description("Java backend API for Interactive Narrative Tavern"));
  }
}
