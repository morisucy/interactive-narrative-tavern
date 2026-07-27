package com.intavern.world;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.auth.model.AuthPayloads.AccountPayload;
import com.intavern.auth.model.AuthPayloads.CapabilitiesPayload;
import com.intavern.auth.model.AuthPayloads.ProfilePayload;
import com.intavern.auth.model.AuthPayloads.QuotaPayload;
import com.intavern.auth.model.AuthPayloads.SessionPayload;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.world.WorldPayloads.PrivateWorldRevisionPayload;
import com.intavern.world.persistence.EligibleWorldModelRecord;
import com.intavern.world.persistence.WorldMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WorldServiceTest {

  @Test
  void sendsTextThroughJavaModelBoundaryAndPersistsOnlyTheReturnedManifest() {
    WorldMapper mapper = mock(WorldMapper.class);
    WorldPersistenceService persistence = mock(WorldPersistenceService.class);
    WorldObjectStorage storage = mock(WorldObjectStorage.class);
    when(mapper.findEligibleModel(eq("account-1"), eq("STANDARD_LOCAL"), any()))
      .thenReturn(Optional.of(new EligibleWorldModelRecord("model-revision-1", "STANDARD_LOCAL")));
    PrivateWorldRevisionPayload expected = new PrivateWorldRevisionPayload(
      "world-1", "revision-1", "CUSTOM_ABC", "Model", 1, "ACTIVE", "PASSED", List.of(),
      new ObjectMapper().createObjectNode(), "PRIVATE", null, null, null, null, Instant.now()
    );
    when(persistence.startUpload(eq("account-1"), any(), eq("source text"), eq(null))).thenReturn("upload-1");
    when(persistence.persistRevision(eq("account-1"), eq(null), eq("upload-1"), any())).thenReturn(expected);

    WorldGenerationAttemptService generation = mock(WorldGenerationAttemptService.class);
    when(generation.generate(eq("account-1"), any(), eq("source text"), eq("upload-1")))
      .thenReturn(new ObjectMapper().createObjectNode().put("worldName", "Model"));
    WorldService service = new WorldService(
      mapper, storage, persistence, generation, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
    );
    PrivateWorldRevisionPayload result = service.createFromText(principal(), new com.intavern.world.dto.CreateCustomWorldRequest(
      "source text", "STANDARD_LOCAL", null
    ));

    assertThat(result).isSameAs(expected);
  }

  private AuthenticatedPrincipal principal() {
    QuotaPayload quota = new QuotaPayload(
      "quota", "TESTER_FULL", "Tester", 99, 9999, 99, 99, true, true,
      Instant.EPOCH, null, List.of()
    );
    return new AuthenticatedPrincipal(
      "account-1",
      new SessionPayload("session", Instant.MAX, Instant.EPOCH),
      new AccountPayload("account-1", "tester@example.com", "tester", "ACTIVE", new ProfilePayload("Tester", "zh-CN", "UTC")),
      new CapabilitiesPayload(List.of("USER"), List.of("world.private.manage"), Map.of("gameplay.custom-world", true),
        List.of("gameplay.custom-world"), quota, List.of())
    );
  }
}
