package com.intavern.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

  @Bean
  public OpenAPI intavernOpenAPI() {
    return new OpenAPI()
      .servers(List.of(new Server().url("/").description("Relative API root")))
      .info(new Info()
        .title("Interactive Narrative Tavern API")
        .version("0.1.0")
        .description("Java backend API for Interactive Narrative Tavern"));
  }

  @Bean
  public OpenApiCustomizer jsonNodeSchemaCustomizer() {
    return openApi -> openApi.getComponents().addSchemas(
      "JsonNode",
      new ObjectSchema().additionalProperties(new Schema<>())
    );
  }

  @Bean
  public OpenApiCustomizer readinessFailureResponseCustomizer() {
    return openApi -> {
      if (openApi.getPaths() == null || openApi.getPaths().get("/api/ready") == null) {
        return;
      }
      var operation = openApi.getPaths().get("/api/ready").getGet();
      if (operation == null || operation.getResponses() == null) {
        return;
      }
      ApiResponse ready = operation.getResponses().get("200");
      if (ready == null) {
        return;
      }
      operation.getResponses().addApiResponse(
        "503",
        new ApiResponse()
          .description("PostgreSQL readiness dependency is unavailable")
          .content(ready.getContent())
      );
    };
  }
}
