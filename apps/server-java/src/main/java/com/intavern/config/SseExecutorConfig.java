package com.intavern.config;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Bounds blocking Attempt snapshot polling so SSE clients cannot exhaust the common pool. */
@Configuration
public class SseExecutorConfig {

  @Bean(name = "sseTaskExecutor")
  public ThreadPoolTaskExecutor sseTaskExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(4);
    executor.setMaxPoolSize(8);
    executor.setQueueCapacity(100);
    executor.setThreadNamePrefix("intavern-sse-");
    executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
    // Attempt state is durable; shutdown should interrupt streams instead of draining queued polls.
    executor.setWaitForTasksToCompleteOnShutdown(false);
    executor.setAwaitTerminationSeconds(5);
    executor.initialize();
    return executor;
  }
}
