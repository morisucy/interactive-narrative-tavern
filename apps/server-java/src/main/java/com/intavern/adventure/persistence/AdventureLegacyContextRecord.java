package com.intavern.adventure.persistence;

public record AdventureLegacyContextRecord(
  int cycleNo,
  String predecessorAdventureId,
  String predecessorWorldName,
  String successorAdventureId,
  String successorWorldName,
  String inheritedFactsJson
) {
}
