package com.intavern.reference;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.config.ReferenceDataProperties;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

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
  @Transactional
  public void run(ApplicationArguments args) {
    if (!properties.importEnabled()) {
      return;
    }
    for (ManifestSource manifest : readManifests()) {
      referenceDataService.importOfficialWorld(manifest.json());
    }
  }

  private List<ManifestSource> readManifests() {
    List<String> configuredLocations = properties.officialWorldManifests();
    if (configuredLocations == null || configuredLocations.isEmpty()) {
      throw new IllegalStateException("At least one official World manifest is required");
    }

    Set<String> seenLocations = new HashSet<>();
    List<ManifestSource> manifests = new ArrayList<>(configuredLocations.size());
    for (String configuredLocation : configuredLocations) {
      String location = configuredLocation == null ? "" : configuredLocation.trim();
      if (location.isEmpty()) {
        throw new IllegalStateException("Official World manifest location must not be blank");
      }
      if (!seenLocations.add(location)) {
        throw new IllegalStateException("Official World manifest location is duplicated: " + location);
      }

      Resource resource = resourceLoader.getResource(location);
      if (!resource.exists()) {
        throw new IllegalStateException("Official World manifest does not exist: " + location);
      }
      try (var input = resource.getInputStream()) {
        JsonNode json = objectMapper.readTree(input);
        if (json == null || !json.isObject()) {
          throw new IllegalStateException("Official World manifest must contain a JSON object: " + location);
        }
        manifests.add(new ManifestSource(json));
      } catch (IOException exception) {
        throw new IllegalStateException("Unable to read official World manifest: " + location, exception);
      }
    }
    return manifests;
  }

  private record ManifestSource(JsonNode json) {
  }
}
