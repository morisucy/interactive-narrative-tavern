package com.intavern.reference.persistence;

public record ActiveWorldRevisionRecord(
  String worldId,
  String worldCode,
  String worldName,
  String revisionId,
  int revisionNo,
  String schemaVersion,
  String contentHash
) {
}
