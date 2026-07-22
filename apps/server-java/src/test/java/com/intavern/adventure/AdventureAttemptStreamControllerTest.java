package com.intavern.adventure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.intavern.adventure.AdventurePayloads.GenerationAttemptPayload;
import com.intavern.security.AuthenticatedPrincipal;
import java.io.IOException;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class AdventureAttemptStreamControllerTest {

  @Test
  void clientDisconnectStopsThePumpWithoutASecondWriteOrErrorCompletion() {
    AdventureService adventures = mock(AdventureService.class);
    AdventureAttemptStreamController controller = new AdventureAttemptStreamController(
      adventures,
      mock(AsyncTaskExecutor.class)
    );
    FailingEmitter emitter = new FailingEmitter(1);
    AtomicBoolean closed = new AtomicBoolean(false);

    controller.pump(
      emitter,
      closed,
      new AuthenticatedPrincipal("account-1", null, null, null),
      "adventure-1",
      "command-1",
      new GenerationAttemptPayload(
        "attempt-1",
        "command-1",
        "OPENING",
        0,
        "STARTED",
        null,
        null,
        null,
        Instant.parse("2026-07-22T00:00:00Z"),
        null,
        null
      ),
      0L,
      "trace-1"
    );

    assertThat(emitter.sendCount).isEqualTo(1);
    assertThat(emitter.completedWithError).isFalse();
    assertThat(closed).isTrue();
    verifyNoInteractions(adventures);
  }

  @Test
  void disconnectWhileSendingRecoveryErrorDoesNotDispatchToJsonAdvice() {
    AdventureService adventures = mock(AdventureService.class);
    AuthenticatedPrincipal principal = new AuthenticatedPrincipal("account-1", null, null, null);
    when(adventures.attemptByCommand(principal, "adventure-1", "command-1"))
      .thenThrow(new IllegalStateException("poll failed"));
    AdventureAttemptStreamController controller = new AdventureAttemptStreamController(
      adventures,
      mock(AsyncTaskExecutor.class)
    );
    FailingEmitter emitter = new FailingEmitter(2);

    controller.pump(
      emitter,
      new AtomicBoolean(false),
      principal,
      "adventure-1",
      "command-1",
      startedAttempt(),
      0L,
      "trace-1"
    );

    assertThat(emitter.sendCount).isEqualTo(2);
    assertThat(emitter.completedWithError).isFalse();
  }

  @Test
  void recoveryFailureOnAnOpenStreamSendsAnErrorEventAndCompletes() {
    AdventureService adventures = mock(AdventureService.class);
    AuthenticatedPrincipal principal = new AuthenticatedPrincipal("account-1", null, null, null);
    when(adventures.attemptByCommand(principal, "adventure-1", "command-1"))
      .thenThrow(new IllegalStateException("poll failed"));
    AdventureAttemptStreamController controller = new AdventureAttemptStreamController(
      adventures,
      mock(AsyncTaskExecutor.class)
    );
    FailingEmitter emitter = new FailingEmitter(-1);

    controller.pump(
      emitter,
      new AtomicBoolean(false),
      principal,
      "adventure-1",
      "command-1",
      startedAttempt(),
      0L,
      "trace-1"
    );

    assertThat(emitter.sendCount).isEqualTo(2);
    assertThat(emitter.completed).isTrue();
    assertThat(emitter.completedWithError).isFalse();
  }

  private GenerationAttemptPayload startedAttempt() {
    return new GenerationAttemptPayload(
      "attempt-1",
      "command-1",
      "OPENING",
      0,
      "STARTED",
      null,
      null,
      null,
      Instant.parse("2026-07-22T00:00:00Z"),
      null,
      null
    );
  }

  private static final class FailingEmitter extends SseEmitter {
    private final int failingSend;
    private int sendCount;
    private boolean completed;
    private boolean completedWithError;

    private FailingEmitter(int failingSend) {
      this.failingSend = failingSend;
    }

    @Override
    public synchronized void complete() {
      completed = true;
    }

    @Override
    public void send(SseEventBuilder builder) throws IOException {
      sendCount += 1;
      if (sendCount == failingSend) {
        throw new IOException("Broken pipe");
      }
    }

    @Override
    public synchronized void completeWithError(Throwable failure) {
      completedWithError = true;
    }
  }
}
