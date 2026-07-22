package com.intavern.reference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.config.ReferenceDataProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.core.io.DefaultResourceLoader;

class OfficialWorldImportRunnerTest {

  private final ObjectMapper objectMapper = new ObjectMapper();

  @TempDir
  Path tempDir;

  @Test
  void importsAllConfiguredManifestsInDeclaredOrder() throws Exception {
    Path first = writeManifest("first.json", "FIRST");
    Path second = writeManifest("second.json", "SECOND");
    ReferenceDataService referenceDataService = mock(ReferenceDataService.class);
    OfficialWorldImportRunner runner = runner(referenceDataService, first, second);

    runner.run(new DefaultApplicationArguments());

    ArgumentCaptor<JsonNode> manifests = ArgumentCaptor.forClass(JsonNode.class);
    verify(referenceDataService, times(2)).importOfficialWorld(manifests.capture());
    assertThat(manifests.getAllValues())
      .extracting(node -> node.path("worldCode").asText())
      .containsExactly("FIRST", "SECOND");
  }

  @Test
  void missingManifestFailsBeforeAnyImport() throws Exception {
    Path first = writeManifest("first.json", "FIRST");
    ReferenceDataService referenceDataService = mock(ReferenceDataService.class);
    OfficialWorldImportRunner runner = new OfficialWorldImportRunner(
      new ReferenceDataProperties(true, List.of(
        first.toUri().toString(),
        tempDir.resolve("missing.json").toUri().toString()
      )),
      new DefaultResourceLoader(),
      objectMapper,
      referenceDataService
    );

    assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("missing.json");
    verifyNoInteractions(referenceDataService);
  }

  @Test
  void malformedManifestFailsBeforeAnyImport() throws Exception {
    Path first = writeManifest("first.json", "FIRST");
    Path malformed = tempDir.resolve("malformed.json");
    Files.writeString(malformed, "{not-json");
    ReferenceDataService referenceDataService = mock(ReferenceDataService.class);
    OfficialWorldImportRunner runner = new OfficialWorldImportRunner(
      new ReferenceDataProperties(true, List.of(
        first.toUri().toString(), malformed.toUri().toString()
      )),
      new DefaultResourceLoader(),
      objectMapper,
      referenceDataService
    );

    assertThatThrownBy(() -> runner.run(new DefaultApplicationArguments()))
      .isInstanceOf(IllegalStateException.class)
      .hasMessageContaining("malformed.json");
    verifyNoInteractions(referenceDataService);
  }

  @Test
  void disabledImportDoesNotReadOrImportManifests() {
    ReferenceDataService referenceDataService = mock(ReferenceDataService.class);
    OfficialWorldImportRunner runner = new OfficialWorldImportRunner(
      new ReferenceDataProperties(false, List.of("classpath:missing.json")),
      new DefaultResourceLoader(),
      objectMapper,
      referenceDataService
    );

    assertThatCode(() -> runner.run(new DefaultApplicationArguments())).doesNotThrowAnyException();
    verifyNoInteractions(referenceDataService);
  }

  private OfficialWorldImportRunner runner(
    ReferenceDataService referenceDataService,
    Path... manifests
  ) {
    return new OfficialWorldImportRunner(
      new ReferenceDataProperties(
        true,
        java.util.Arrays.stream(manifests).map(path -> path.toUri().toString()).toList()
      ),
      new DefaultResourceLoader(),
      objectMapper,
      referenceDataService
    );
  }

  private Path writeManifest(String fileName, String worldCode) throws IOException {
    Path path = tempDir.resolve(fileName);
    Files.writeString(path, "{\"worldCode\":\"" + worldCode + "\"}");
    return path;
  }
}
