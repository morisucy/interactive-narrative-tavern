package com.intavern.reference;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;

public enum ConfigurationKind {
  WORLD_REVISION,
  MODEL_PROFILE_REVISION,
  GENERATION_POLICY_RELEASE,
  QUOTA_PLAN_REVISION;

  public static ConfigurationKind parse(String value) {
    try {
      return valueOf(value.trim().toUpperCase().replace('-', '_'));
    } catch (RuntimeException exception) {
      throw new BusinessException(ErrorCode.BAD_REQUEST);
    }
  }
}
