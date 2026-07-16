package com.intavern.reference;

public enum ConfigurationLifecycle {
  DRAFT,
  VALIDATED,
  ACTIVE,
  RETIRED;

  public ConfigurationLifecycle validate() {
    if (this != DRAFT) {
      throw new IllegalStateException("Only a DRAFT configuration revision can be validated");
    }
    return VALIDATED;
  }

  public ConfigurationLifecycle activate() {
    if (this != VALIDATED && this != RETIRED) {
      throw new IllegalStateException("Only a VALIDATED or RETIRED configuration revision can be activated");
    }
    return ACTIVE;
  }

  public ConfigurationLifecycle retire() {
    if (this != ACTIVE) {
      throw new IllegalStateException("Only an ACTIVE configuration revision can be retired");
    }
    return RETIRED;
  }

  public boolean isImmutable() {
    return this == ACTIVE || this == RETIRED;
  }
}
