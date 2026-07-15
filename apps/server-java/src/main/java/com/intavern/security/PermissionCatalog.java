package com.intavern.security;

import java.util.Collections;
import java.util.SortedSet;
import java.util.TreeSet;

public final class PermissionCatalog {

  public static final String ACCOUNT_PROFILE_UPDATE = "account.profile.update";
  public static final String AUDIT_READ = "audit.read";
  public static final String AUTH_ME_READ = "auth.me.read";
  public static final String AUTH_SESSION_REVOKE_SELF = "auth.session.revoke.self";
  public static final String GAME_PLAY = "game.play";
  public static final String GAME_SESSION_MANAGE = "game.session.manage";
  public static final String GAME_SESSION_READ = "game.session.read";
  public static final String OPS_CONSOLE_READ = "ops.console.read";
  public static final String OPS_DEPLOY_TRIGGER = "ops.deploy.trigger";
  public static final String QUOTA_USAGE_READ = "quota.usage.read";
  public static final String RELEASE_READ = "release.read";
  public static final String USER_MANAGE = "user.manage";
  public static final String USER_READ = "user.read";
  public static final String WORLD_MANAGE = "world.manage";
  public static final String WORLD_READ = "world.read";

  private static final SortedSet<String> CODES = Collections.unmodifiableSortedSet(new TreeSet<>(java.util.Set.of(
    ACCOUNT_PROFILE_UPDATE,
    AUDIT_READ,
    AUTH_ME_READ,
    AUTH_SESSION_REVOKE_SELF,
    GAME_PLAY,
    GAME_SESSION_MANAGE,
    GAME_SESSION_READ,
    OPS_CONSOLE_READ,
    OPS_DEPLOY_TRIGGER,
    QUOTA_USAGE_READ,
    RELEASE_READ,
    USER_MANAGE,
    USER_READ,
    WORLD_MANAGE,
    WORLD_READ
  )));

  private PermissionCatalog() {
  }

  public static SortedSet<String> codes() {
    return CODES;
  }
}
