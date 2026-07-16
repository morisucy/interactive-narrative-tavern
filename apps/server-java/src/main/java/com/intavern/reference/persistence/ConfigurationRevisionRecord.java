package com.intavern.reference.persistence;

import com.intavern.reference.ConfigurationLifecycle;

public record ConfigurationRevisionRecord(
  String kind,
  String id,
  String rootCode,
  String rootName,
  int revisionNo,
  ConfigurationLifecycle lifecycle,
  String schemaVersion,
  String outputContract,
  String contentHash
) {
}
