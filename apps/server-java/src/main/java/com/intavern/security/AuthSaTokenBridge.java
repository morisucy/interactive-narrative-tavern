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
    return authMapper.findPermissionCodesByUserId(String.valueOf(loginId));
  }

  @Override
  public List<String> getRoleList(Object loginId, String loginType) {
    return authMapper.findRoleCodesByUserId(String.valueOf(loginId));
  }
}
