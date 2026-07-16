package com.intavern.config;

import java.time.Clock;
import java.time.ZoneOffset;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration
public class TimeConfig {

  @Bean
  public ControllableClock controllableClock() {
    return new ControllableClock(ZoneOffset.UTC);
  }

  @Bean
  @Primary
  public Clock applicationClock(ControllableClock controllableClock) {
    return controllableClock;
  }
}
