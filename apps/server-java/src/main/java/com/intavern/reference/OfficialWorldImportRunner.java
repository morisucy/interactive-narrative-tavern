package com.intavern.reference;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.config.ReferenceDataProperties;
import java.io.IOException;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class OfficialWorldImportRunner implements ApplicationRunner {

  private final ReferenceDataProperties properties;
  private final ResourceLoader resourceLoader;
  private final ObjectMapper objectMapper;
  private final ReferenceDataService referenceDataService;

  public OfficialWorldImportRunner(
    ReferenceDataProperties properties,
    ResourceLoader resourceLoader,
    ObjectMapper objectMapper,
    ReferenceDataService referenceDataService
  ) {
    this.properties = properties;
    this.resourceLoader = resourceLoader;
    this.objectMapper = objectMapper;
    this.referenceDataService = referenceDataService;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (!properties.importEnabled()) {
      return;
    }
    Resource manifest = resourceLoader.getResource(properties.officialWorldManifest());
    if (!manifest.exists()) {
      throw new IllegalStateException("Official World manifest does not exist: " + properties.officialWorldManifest());
    }
    try (var input = manifest.getInputStream()) {
      JsonNode json = objectMapper.readTree(input);
      referenceDataService.importOfficialWorld(json);
    } catch (IOException exception) {
      throw new IllegalStateException("Unable to read official World manifest", exception);
    }
  }
}
