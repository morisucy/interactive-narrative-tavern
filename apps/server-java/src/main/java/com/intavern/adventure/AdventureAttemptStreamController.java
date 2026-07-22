package com.intavern.adventure;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.intavern.adventure.AdventurePayloads.GenerationAttemptPayload;
import com.intavern.common.web.TraceIdFilter;
import com.intavern.security.AuthenticatedPrincipal;
import com.intavern.security.CurrentUserContext;
import com.intavern.security.PermissionCatalog;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

/**
 * Projects one persisted Generation Attempt as a reconnectable SSE stream.
 * The stream never starts work and never owns cancellation; the command and
 * status endpoints remain the only mutation and recovery authority.
 */
@RestController
@RequestMapping("/api/v1/adventures")
public class AdventureAttemptStreamController {

  private static final long POLL_INTERVAL_MS = 500L;
  private static final long STREAM_TIMEOUT_MS = 120_000L;

  private final AdventureService adventures;
  private final AsyncTaskExecutor executor;

  public AdventureAttemptStreamController(
    AdventureService adventures,
    @Qualifier("sseTaskExecutor") AsyncTaskExecutor executor
  ) {
    this.adventures = adventures;
    this.executor = executor;
  }

  @GetMapping(
    value = "/{adventureId}/attempts/by-command/{commandId}/stream",
    produces = MediaType.TEXT_EVENT_STREAM_VALUE
  )
  @ApiResponses({
    @ApiResponse(
      responseCode = "200",
      description = "Persisted Generation Attempt event stream",
      content = @Content(mediaType = MediaType.TEXT_EVENT_STREAM_VALUE, schema = @Schema(type = "string"))
    ),
    @ApiResponse(responseCode = "401", description = "Authentication required"),
    @ApiResponse(responseCode = "403", description = "Adventure play permission required"),
    @ApiResponse(responseCode = "404", description = "Generation Attempt not found")
  })
  @SaCheckPermission(PermissionCatalog.ADVENTURE_PLAY)
  public SseEmitter stream(
    @PathVariable String adventureId,
    @PathVariable String commandId,
    @RequestParam(defaultValue = "0") long lastEventId,
    HttpServletRequest request
  ) {
    AuthenticatedPrincipal principal = CurrentUserContext.require();
    GenerationAttemptPayload initial = adventures.attemptByCommand(
      principal, adventureId, commandId
    );
    SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
    AtomicBoolean closed = new AtomicBoolean(false);
    emitter.onCompletion(() -> closed.set(true));
    emitter.onTimeout(() -> {
      closed.set(true);
      emitter.complete();
    });
    emitter.onError(error -> closed.set(true));

    String traceId = traceId(request);
    try {
      CompletableFuture.runAsync(() -> pump(
        emitter,
        closed,
        principal,
        adventureId,
        commandId,
        initial,
        Math.max(0L, lastEventId),
        traceId
      ), executor);
    } catch (RuntimeException rejected) {
      sendError(emitter, 1L, "STREAM_BUSY", traceId);
    }
    return emitter;
  }

  void pump(
    SseEmitter emitter,
    AtomicBoolean closed,
    AuthenticatedPrincipal principal,
    String adventureId,
    String commandId,
    GenerationAttemptPayload initial,
    long lastEventId,
    String traceId
  ) {
    GenerationAttemptPayload current = initial;
    long eventId = Math.max(0L, lastEventId);
    try {
      while (!closed.get()) {
        eventId += 1;
        send(emitter, eventId, "attempt", current);
        if (GenerationAttemptStatus.fromPersistence(current.status()).isTerminal()) {
          send(emitter, eventId + 1, "done", current);
          emitter.complete();
          return;
        }

        GenerationAttemptPayload next = current;
        while (!closed.get() && next.equals(current)) {
          Thread.sleep(POLL_INTERVAL_MS);
          next = adventures.attemptByCommand(principal, adventureId, commandId);
        }
        current = next;
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      if (!closed.get()) {
        sendError(emitter, eventId + 1, "STREAM_INTERRUPTED", traceId);
      }
    } catch (StreamWriteException exception) {
      // A disconnected client is a transport close, not an Attempt recovery failure.
      // Do not write again or dispatch the committed SSE response to JSON advice.
      closed.set(true);
    } catch (RuntimeException exception) {
      if (!closed.get()) {
        sendError(emitter, eventId + 1, "STREAM_RECOVERY_FAILED", traceId);
      }
    }
  }

  private void send(
    SseEmitter emitter,
    long eventId,
    String eventName,
    GenerationAttemptPayload payload
  ) {
    try {
      emitter.send(SseEmitter.event().id(Long.toString(eventId)).name(eventName).data(payload));
    } catch (IOException exception) {
      throw new StreamWriteException(exception);
    }
  }

  private void sendError(SseEmitter emitter, long eventId, String code, String traceId) {
    try {
      emitter.send(SseEmitter.event().id(Long.toString(eventId)).name("error")
        .data(new StreamError(code, "Attempt stream could not be recovered", traceId)));
      emitter.complete();
    } catch (IOException ignored) {
      // The servlet container owns disconnect completion after a failed write.
    }
  }

  private String traceId(HttpServletRequest request) {
    Object traceId = request.getAttribute(TraceIdFilter.MDC_KEY);
    return traceId instanceof String value ? value : "unknown";
  }

  private record StreamError(String code, String message, String traceId) {
  }

  private static final class StreamWriteException extends RuntimeException {
    private StreamWriteException(IOException cause) {
      super(cause);
    }
  }
}
