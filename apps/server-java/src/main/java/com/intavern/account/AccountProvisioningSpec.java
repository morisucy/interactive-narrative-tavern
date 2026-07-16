package com.intavern.account;

import java.util.List;

public record AccountProvisioningSpec(
  String id,
  String email,
  String nickname,
  String password,
  String roleCode,
  String quotaPlanCode,
  List<String> featureCodes
) {
  public AccountProvisioningSpec {
    featureCodes = List.copyOf(featureCodes);
  }
}
