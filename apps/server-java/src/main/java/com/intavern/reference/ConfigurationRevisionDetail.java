package com.intavern.reference;

import com.fasterxml.jackson.databind.JsonNode;
import com.intavern.reference.persistence.ConfigurationRevisionRecord;

public record ConfigurationRevisionDetail(
  ConfigurationRevisionRecord revision,
  JsonNode content
) {
}
