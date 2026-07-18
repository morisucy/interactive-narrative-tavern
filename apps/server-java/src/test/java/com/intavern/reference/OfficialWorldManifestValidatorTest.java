package com.intavern.reference;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class OfficialWorldManifestValidatorTest {

  private final ObjectMapper objectMapper = new ObjectMapper();
  private final OfficialWorldManifestValidator validator = new OfficialWorldManifestValidator(objectMapper);

  @Test
  void acceptsTheVersionedOfficialManifest() throws Exception {
    for (String file : java.util.List.of("emberfall-v1.json", "emberfall-v2.json")) {
      try (var input = new ClassPathResource("reference/worlds/" + file).getInputStream()) {
        assertThatCode(() -> validator.validate(objectMapper.readTree(input))).doesNotThrowAnyException();
      }
    }
  }

  @Test
  void rejectsUnknownAndIncompleteNestedContent() throws Exception {
    var manifest = objectMapper.readTree("""
      {
        "worldCode":"EMBERFALL",
        "worldName":"Emberfall",
        "revisionNo":1,
        "schemaVersion":"intavern.world.v1",
        "activateOnFirstImport":true,
        "title":"Emberfall",
        "theme":"Frontier",
        "premise":"A sealed letter arrives.",
        "opening":{"location":"Inn"},
        "rules":{"initialAttributes":{"resolve":3,"insight":3,"vitality":3},"maxRounds":12},
        "unexpected":true
      }
      """);

    assertThatThrownBy(() -> validator.validate(manifest))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("schema validation");
  }
}
