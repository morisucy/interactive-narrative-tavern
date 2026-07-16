package com.intavern.security;

import cn.dev33.satoken.stp.SaLoginModel;
import cn.dev33.satoken.stp.StpUtil;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class SaTokenAccessTokenLoginState implements AccessTokenLoginState {

  private final Clock clock;

  public SaTokenAccessTokenLoginState(Clock clock) {
    this.clock = clock;
  }

  @Override
  public void bind(String accessToken, String accountId, Instant expiresAt) {
    long remainingSeconds = Duration.between(clock.instant(), expiresAt).toSeconds();
    if (remainingSeconds <= 0 || accountId.equals(String.valueOf(StpUtil.getLoginIdByToken(accessToken)))) {
      return;
    }
    StpUtil.getStpLogic().createLoginSession(accountId, SaLoginModel.create()
      .setToken(accessToken)
      .setTimeout(remainingSeconds)
      .setIsLastingCookie(false)
      .setIsWriteHeader(false));
  }

  @Override
  public String accountId(String accessToken) {
    Object loginId = StpUtil.getLoginIdByToken(accessToken);
    return loginId == null ? null : String.valueOf(loginId);
  }

  @Override
  public void revoke(String accessToken) {
    StpUtil.logoutByTokenValue(accessToken);
  }
}
