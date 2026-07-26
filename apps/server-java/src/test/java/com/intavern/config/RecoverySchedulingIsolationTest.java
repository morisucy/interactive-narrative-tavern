package com.intavern.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.intavern.adventure.AdventureGenerationRecoveryScheduler;
import com.intavern.auth.AccountMailDeliveryRecoveryScheduler;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class RecoverySchedulingIsolationTest {

  @Test
  void blockingMailRecoveryCannotBlockGenerationRecovery() throws Exception {
    PersistentJobSchedulerConfig config = new PersistentJobSchedulerConfig();
    ThreadPoolTaskScheduler defaultScheduler = config.taskScheduler();
    ThreadPoolTaskScheduler mailScheduler = config.accountMailRecoveryTaskScheduler();
    ThreadPoolTaskScheduler generationScheduler = config.generationRecoveryTaskScheduler();
    defaultScheduler.afterPropertiesSet();
    mailScheduler.afterPropertiesSet();
    generationScheduler.afterPropertiesSet();
    CountDownLatch mailStarted = new CountDownLatch(1);
    CountDownLatch releaseMail = new CountDownLatch(1);
    CountDownLatch generationRan = new CountDownLatch(1);

    try {
      mailScheduler.schedule(() -> {
        mailStarted.countDown();
        try {
          releaseMail.await();
        } catch (InterruptedException exception) {
          Thread.currentThread().interrupt();
        }
      }, Instant.now());
      await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
        assertThat(mailStarted.getCount()).isZero()
      );

      generationScheduler.schedule(generationRan::countDown, Instant.now());

      await().atMost(Duration.ofSeconds(2)).untilAsserted(() ->
        assertThat(generationRan.getCount()).isZero()
      );
      assertThat(schedulerName(AccountMailDeliveryRecoveryScheduler.class))
        .isEqualTo("accountMailRecoveryTaskScheduler");
      assertThat(schedulerName(AdventureGenerationRecoveryScheduler.class))
        .isEqualTo("generationRecoveryTaskScheduler");
      assertThat(defaultScheduler.getThreadNamePrefix()).isEqualTo("intavern-scheduling-");
      assertThat(mailScheduler.getThreadNamePrefix()).isEqualTo("intavern-mail-recovery-");
      assertThat(generationScheduler.getThreadNamePrefix()).isEqualTo("intavern-generation-recovery-");
    } finally {
      releaseMail.countDown();
      defaultScheduler.shutdown();
      mailScheduler.shutdown();
      generationScheduler.shutdown();
    }
  }

  private String schedulerName(Class<?> schedulerType) throws NoSuchMethodException {
    Method method = schedulerType.getDeclaredMethod("recoverScheduled");
    return method.getAnnotation(Scheduled.class).scheduler();
  }
}
