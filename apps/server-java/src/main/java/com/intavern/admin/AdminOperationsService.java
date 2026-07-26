package com.intavern.admin;

import com.intavern.auth.AccountMailDeliveryJobService;
import com.intavern.auth.AccountMailDeliveryReconciliationService;
import com.intavern.auth.persistence.AccountMailDeliveryAdminRecord;
import com.intavern.auth.persistence.AccountMailDeliveryJobSummaryRow;
import com.intavern.config.MailJobRunnerProperties;
import com.intavern.config.RuntimeJobGate;
import com.intavern.config.RuntimeRoleProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/** Builds read-only operational summaries without exposing individual Job data. */
@Service
public class AdminOperationsService {

  private final AccountMailDeliveryJobService accountMailJobs;
  private final AccountMailDeliveryReconciliationService reconciliation;
  private final MailJobRunnerProperties mailJobRunner;
  private final RuntimeJobGate runtimeJobGate;
  private final RuntimeRoleProperties runtime;

  public AdminOperationsService(
    AccountMailDeliveryJobService accountMailJobs,
    AccountMailDeliveryReconciliationService reconciliation,
    MailJobRunnerProperties mailJobRunner,
    RuntimeJobGate runtimeJobGate,
    RuntimeRoleProperties runtime
  ) {
    this.accountMailJobs = accountMailJobs;
    this.reconciliation = reconciliation;
    this.mailJobRunner = mailJobRunner;
    this.runtimeJobGate = runtimeJobGate;
    this.runtime = runtime;
  }

  public AccountMailJobDiagnosticsPayload accountMailJobDiagnostics() {
    AccountMailDeliveryJobSummaryRow summary = accountMailJobs.summarize();
    boolean roleAllowsConsumption = runtimeJobGate.allowsPersistentJobConsumption();
    boolean runnerConfiguredEnabled = mailJobRunner.enabled();
    return new AccountMailJobDiagnosticsPayload(
      summary.observedAt(),
      runtime.role().name(),
      runnerConfiguredEnabled,
      roleAllowsConsumption,
      runnerConfiguredEnabled && roleAllowsConsumption,
      summary.totalCount(),
      summary.backlogCount(),
      summary.dueCount(),
      summary.scheduledRetryCount(),
      summary.runningCount(),
      summary.expiredLeaseCount(),
      summary.deadLetterCount(),
      summary.reconciliationRequiredCount(),
      summary.completedCount(),
      summary.nextAttemptAt()
    );
  }

  public List<AccountMailDeliveryAdminRecord> reconciliationRequired(int limit) {
    return reconciliation.listRequired(limit);
  }

  public record AccountMailJobDiagnosticsPayload(
    Instant observedAt,
    String runtimeRole,
    boolean runnerConfiguredEnabled,
    boolean roleAllowsConsumption,
    boolean runnerExpectedActive,
    long totalCount,
    long backlogCount,
    long dueCount,
    long scheduledRetryCount,
    long runningCount,
    long expiredLeaseCount,
    long deadLetterCount,
    long reconciliationRequiredCount,
    long completedCount,
    @Schema(nullable = true) Instant nextAttemptAt
  ) {
  }
}
