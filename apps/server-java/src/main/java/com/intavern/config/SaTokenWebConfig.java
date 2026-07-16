package com.intavern.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import com.intavern.security.CurrentUserInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class SaTokenWebConfig implements WebMvcConfigurer {

  private final CurrentUserInterceptor currentUserInterceptor;

  public SaTokenWebConfig(CurrentUserInterceptor currentUserInterceptor) {
    this.currentUserInterceptor = currentUserInterceptor;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(currentUserInterceptor).addPathPatterns("/api/v1/**");
    registry.addInterceptor(new SaInterceptor()).addPathPatterns("/api/v1/**");
  }
}
