package com.intavern.testconsole;

import com.intavern.generation.GenerationCancellation;
import com.intavern.generation.NarrativeModelClient.GenerationResponse;

public interface EphemeralProviderTransport {
  EphemeralProviderProbe probe(EphemeralModelProfile profile, char[] credential);

  GenerationResponse generate(
    EphemeralModelProfile profile,
    char[] credential,
    String prompt,
    GenerationCancellation cancellation
  );
}
