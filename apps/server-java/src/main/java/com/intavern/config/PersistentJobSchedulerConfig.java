package com.intavern.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/** Isolates blocking persistent Job recovery domains from the shared Spring scheduler. */
@Configuration
public class PersistentJobSchedulerConfig {

  @Bean(name = "taskScheduler")
  public ThreadPoolTaskScheduler taskScheduler() {
    return scheduler("intavern-scheduling-");
  }

  @Bean(name = "accountMailRecoveryTaskScheduler")
  public ThreadPoolTaskScheduler accountMailRecoveryTaskScheduler() {
    return scheduler("intavern-mail-recovery-");
  }

  @Bean(name = "generationRecoveryTaskScheduler")
  public ThreadPoolTaskScheduler generationRecoveryTaskScheduler() {
    return scheduler("intavern-generation-recovery-");
  }

  private ThreadPoolTaskScheduler scheduler(String threadNamePrefix) {
    ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(1);
    scheduler.setThreadNamePrefix(threadNamePrefix);
    scheduler.setRemoveOnCancelPolicy(true);
    scheduler.setWaitForTasksToCompleteOnShutdown(false);
    scheduler.setAwaitTerminationSeconds(5);
    return scheduler;
  }
}
