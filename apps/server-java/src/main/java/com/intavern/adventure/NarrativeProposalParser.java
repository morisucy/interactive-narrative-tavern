package com.intavern.adventure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class NarrativeProposalParser {

  private final ObjectMapper objectMapper;

  public NarrativeProposalParser(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public NarrativeProposal parse(String rawOutput) {
    try {
      JsonNode root = objectMapper.readTree(rawOutput);
      if (root == null || !root.isObject()) {
        throw new InvalidNarrativeProposalException();
      }
      String narrative = requiredText(root.path("narrative"), 20_000);
      JsonNode choicesNode = root.path("choices");
      if (!choicesNode.isArray() || choicesNode.isEmpty() || choicesNode.size() > 100) {
        throw new InvalidNarrativeProposalException();
      }
      List<String> choices = new ArrayList<>();
      for (JsonNode choice : choicesNode) {
        choices.add(requiredText(choice, 4000));
      }
      return new NarrativeProposal(narrative, List.copyOf(choices));
    } catch (JsonProcessingException exception) {
      throw new InvalidNarrativeProposalException();
    }
  }

  private String requiredText(JsonNode node, int maxLength) {
    if (!node.isTextual()) {
      throw new InvalidNarrativeProposalException();
    }
    String value = node.asText().trim();
    if (value.isEmpty() || value.length() > maxLength) {
      throw new InvalidNarrativeProposalException();
    }
    return value;
  }

  public record NarrativeProposal(String narrative, List<String> choices) {
  }

  public static final class InvalidNarrativeProposalException extends RuntimeException {
  }
}
