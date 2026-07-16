package com.intavern.security;

import java.util.Collections;
import java.util.SortedSet;
import java.util.TreeSet;

public final class PermissionCatalog {

  public static final String ACCOUNT_PROFILE_UPDATE = "account.profile.update";
  public static final String ACCOUNT_READ = "account.read";
  public static final String ACCESS_ROLE_ASSIGN = "access.role.assign";
  public static final String AUTH_ME_READ = "auth.me.read";
  public static final String ADVENTURE_READ = "adventure.read";
  public static final String QUOTA_USAGE_READ = "quota.usage.read";

  private static final SortedSet<String> CODES = Collections.unmodifiableSortedSet(new TreeSet<>(java.util.Set.of(
    ACCOUNT_PROFILE_UPDATE,
    ACCOUNT_READ,
    ACCESS_ROLE_ASSIGN,
    AUTH_ME_READ,
    ADVENTURE_READ,
    QUOTA_USAGE_READ
  )));

  private PermissionCatalog() {
  }

  public static SortedSet<String> codes() {
    return CODES;
  }
}
