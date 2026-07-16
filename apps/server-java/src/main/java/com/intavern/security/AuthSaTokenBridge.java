package com.intavern.security;

import cn.dev33.satoken.stp.StpInterface;
import com.intavern.auth.persistence.AuthMapper;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class AuthSaTokenBridge implements StpInterface {

  private final AuthMapper authMapper;

  public AuthSaTokenBridge(AuthMapper authMapper) {
    this.authMapper = authMapper;
  }

  @Override
  public List<String> getPermissionList(Object loginId, String loginType) {
    String accountId = String.valueOf(loginId);
    return isActive(accountId) ? authMapper.findPermissionCodesByAccountId(accountId) : List.of();
  }

  @Override
  public List<String> getRoleList(Object loginId, String loginType) {
    String accountId = String.valueOf(loginId);
    return isActive(accountId) ? authMapper.findRoleCodesByAccountId(accountId) : List.of();
  }

  private boolean isActive(String accountId) {
    return authMapper.findAccountById(accountId).map(account -> "ACTIVE".equals(account.status())).orElse(false);
  }
}
