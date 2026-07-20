package com.intavern.admin;

import com.intavern.admin.AdminService.AdminAttemptDiagnosticsPayload;
import com.intavern.admin.persistence.AdminMapper;
import com.intavern.adventure.GenerationTransactionService;
import com.intavern.generation.GenerationExecutionRegistry;
import com.intavern.security.AuthenticatedPrincipal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bounded Player Support commands that reuse authoritative Adventure state transitions. */
@Service
public class AdminGenerationSupportService {

  private final GenerationTransactionService generationTransactions;
  private final GenerationExecutionRegistry executions;
  private final AdminService adminService;
  private final AdminMapper adminMapper;
  private final Clock clock;

  public AdminGenerationSupportService(
    GenerationTransactionService generationTransactions,
    GenerationExecutionRegistry executions,
    AdminService adminService,
    AdminMapper adminMapper,
    Clock clock
  ) {
    this.generationTransactions = generationTransactions;
    this.executions = executions;
    this.adminService = adminService;
    this.adminMapper = adminMapper;
    this.clock = clock;
  }

  @Transactional
  public AdminAttemptDiagnosticsPayload cancelAttempt(
    AuthenticatedPrincipal principal,
    String adventureId,
    String commandId,
    String reason,
    String requestId
  ) {
    GenerationTransactionService.GenerationCancellationResult cancellation =
      generationTransactions.cancelByCommandForSupport(adventureId, commandId);
    if (cancellation.cancelled()) {
      executions.requestCancellation(cancellation.attemptId());
    }
    Instant now = clock.instant();
    adminMapper.insertAdminCommandAudit(
      UUID.randomUUID().toString(), principal.accountId(), "GENERATION_ATTEMPT_CANCELLED_BY_SUPPORT",
      "ADVENTURE", adventureId, requestId, reason,
      (cancellation.cancelled() ? "CANCELLED" : "ALREADY_TERMINAL") + ";attemptId=" + cancellation.attemptId(),
      now
    );
    return adminService.listAdventureAttempts(principal, adventureId).stream()
      .filter(attempt -> attempt.attemptId().equals(cancellation.attemptId()))
      .findFirst()
      .orElseThrow();
  }
}
