package com.intavern.reference;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import java.io.IOException;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class OfficialWorldManifestValidator {

  private static final String SCHEMA_LOCATION =
    "reference/schema/intavern.world.v1.schema.json";

  private final JsonSchema schema;

  public OfficialWorldManifestValidator(ObjectMapper objectMapper) {
    try (var input = new ClassPathResource(SCHEMA_LOCATION).getInputStream()) {
      JsonNode schemaDocument = objectMapper.readTree(input);
      schema = JsonSchemaFactory
        .getInstance(SpecVersion.VersionFlag.V202012)
        .getSchema(schemaDocument);
    } catch (IOException exception) {
      throw new IllegalStateException("Unable to load official World manifest schema", exception);
    }
  }

  public void validate(JsonNode manifest) {
    var messages = schema.validate(manifest);
    if (!messages.isEmpty()) {
      String detail = messages.stream()
        .map(Object::toString)
        .sorted()
        .collect(Collectors.joining("; "));
      throw new IllegalStateException("Official World manifest failed schema validation: " + detail);
    }
  }
}
