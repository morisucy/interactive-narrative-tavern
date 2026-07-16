package com.intavern.testconsole;

import java.util.Set;

public record TestScenarioDefinition(
  TestScenarioCode code,
  String category,
  Set<String> parameters
) {
}
