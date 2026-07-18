package com.intavern.world;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** Baseline automated block checks; publication review remains a separate workflow. */
@Component
public class WorldSafetyAssessor {

  public Assessment assess(JsonNode manifest) {
    String content = manifest.toString().toLowerCase(Locale.ROOT);
    List<String> reasons = new ArrayList<>();
    if (content.contains("<script") || content.contains("javascript:")) {
      reasons.add("ACTIVE_SCRIPT_CONTENT");
    }
    if (content.contains("ignore previous instructions")
      || content.contains("ignore all previous instructions")
      || content.contains("system prompt")) {
      reasons.add("PROMPT_INJECTION_PATTERN");
    }
    return new Assessment(reasons.isEmpty() ? "PASSED" : "BLOCKED", List.copyOf(reasons));
  }

  public record Assessment(String status, List<String> reasonCodes) {
  }
}
