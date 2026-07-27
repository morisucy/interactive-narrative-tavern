package com.intavern.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.adventure.AdventureRules;
import com.intavern.reference.OfficialWorldManifestValidator;
import com.intavern.world.persistence.WorldMapper;
import com.intavern.world.persistence.WorldRevisionRecord;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WorldPersistenceServiceTest {

  @Test
  void createsServerOwnedWorldAndActiveRevisionOnlyAfterValidation() throws Exception {
    WorldMapper mapper = mock(WorldMapper.class);
    OfficialWorldManifestValidator validator = mock(OfficialWorldManifestValidator.class);
    WorldSafetyAssessor assessor = mock(WorldSafetyAssessor.class);
    ObjectMapper objectMapper = new ObjectMapper();
    AdventureRules rules = new AdventureRules(objectMapper);
    when(assessor.assess(any())).thenReturn(new WorldSafetyAssessor.Assessment("PASSED", List.of()));
    when(mapper.findOwnedWorldForUpdate("account-1", "world-1")).thenReturn(Optional.empty());
    WorldRevisionRecord stored = new WorldRevisionRecord(
      "world-1", "revision-1", "CUSTOM_ONE", "余烬边境", 1, "ACTIVE", "PASSED", "[]",
      "{\"worldName\":\"余烬边境\"}", "PRIVATE", null, null, null, null, Instant.EPOCH
    );
    when(mapper.findOwnedRevision(eq("account-1"), any())).thenReturn(Optional.of(stored));

    WorldPersistenceService service = new WorldPersistenceService(
      mapper, objectMapper, validator, rules, assessor, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
    );
    com.fasterxml.jackson.databind.JsonNode manifest;
    try (var input = new org.springframework.core.io.ClassPathResource("reference/worlds/emberfall-v1.json").getInputStream()) {
      manifest = objectMapper.readTree(input);
    };
    var result = service.persistRevision("account-1", null, "upload-1", manifest);

    assertThat(result.worldRevisionId()).isEqualTo("revision-1");
    verify(validator).validate(any());
    verify(mapper).insertWorld(any(), any(), eq("余烬边境"), eq("account-1"), eq(Instant.EPOCH));
    verify(mapper).insertRevision(any(), any(), eq(1), eq("ACTIVE"), any(), any(), eq(Instant.EPOCH));
    verify(mapper).insertSafetyAssessment(any(), eq("PASSED"), eq("[]"), eq(Instant.EPOCH));
    verify(mapper).completeUpload(eq("upload-1"), eq("account-1"), any(), any(), any(), any(), eq(Instant.EPOCH));
  }
}
