package com.intavern.quota;

import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.quota.persistence.QuotaConsumptionRecord;
import com.intavern.quota.persistence.EffectiveQuotaPlanRecord;
import com.intavern.quota.persistence.ExpiredReservationRecord;
import com.intavern.quota.persistence.QuotaAdjustmentRecord;
import com.intavern.quota.persistence.QuotaLimitRecord;
import com.intavern.quota.persistence.QuotaMapper;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuotaService {

  private static final Duration RESERVATION_TTL = Duration.ofMinutes(10);
  private static final LocalDate EPOCH_DAY = LocalDate.of(1970, 1, 1);
  private static final LocalDate EPOCH_WEEK = LocalDate.of(1970, 1, 5);

  private final QuotaMapper mapper;

  public QuotaService(QuotaMapper mapper) {
    this.mapper = mapper;
  }

  @Transactional
  public void reserve(
    String attemptId,
    String accountId,
    String adventureId,
    String quotaPlanRevisionId,
    int maxTokensPerAttempt,
    Instant now
  ) {
    mapper.lockAccount(accountId);
    List<EvaluatedQuotaLimit> limits = evaluateLimits(accountId, quotaPlanRevisionId, now);
    EnumSet<QuotaMetric> configured = EnumSet.noneOf(QuotaMetric.class);
    for (EvaluatedQuotaLimit limit : limits) {
      QuotaMetric metric = limit.metric();
      configured.add(metric);
      long demand = demand(metric, maxTokensPerAttempt);
      long remaining = limit.remaining();
      if (demand > remaining) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("metric", metric.name());
        details.put("remaining", Math.max(0, remaining));
        details.put("required", demand);
        if (limit.window().end() != null) {
          details.put("resetAt", limit.window().end());
        }
        throw new BusinessException(ErrorCode.QUOTA_EXCEEDED, details);
      }
    }
    if (!configured.containsAll(EnumSet.allOf(QuotaMetric.class))) {
      throw new IllegalStateException("Pinned Quota Plan Revision is missing required limits");
    }
    mapper.insertReservation(
      UUID.randomUUID().toString(), attemptId, accountId, adventureId, quotaPlanRevisionId,
      1, maxTokensPerAttempt, now, now.plus(RESERVATION_TTL)
    );
  }

  /** Reserves the same governed quota budget for a generation that has no Adventure yet. */
  @Transactional
  public void reserveCustomWorld(
    String attemptId,
    String accountId,
    String quotaPlanRevisionId,
    int maxTokensPerAttempt,
    Instant now
  ) {
    reserve(attemptId, accountId, null, quotaPlanRevisionId, maxTokensPerAttempt, now);
  }

  @Transactional(readOnly = true)
  public List<QuotaMeter> meters(String accountId, String quotaPlanRevisionId, Instant now) {
    return evaluateLimits(accountId, quotaPlanRevisionId, now).stream()
      .map(EvaluatedQuotaLimit::toMeter)
      .toList();
  }

  @Transactional(readOnly = true)
  public QuotaSummary summary(String accountId, Instant now) {
    EffectiveQuotaPlanRecord plan = mapper.findEffectivePlan(accountId, now)
      .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    return new QuotaSummary(
      plan.quotaPlanRevisionId(),
      plan.planCode(),
      plan.planName(),
      plan.effectiveFrom(),
      plan.effectiveTo(),
      meters(accountId, plan.quotaPlanRevisionId(), now)
    );
  }

  @Transactional
  public QuotaAdjustmentRecord appendAdjustment(AppendQuotaAdjustmentCommand command) {
    String reason = command.reason() == null ? "" : command.reason().trim();
    if (command.amount() == 0 || reason.isEmpty() || reason.length() > 500
      || command.effectiveFrom() == null
      || (command.effectiveTo() != null && !command.effectiveTo().isAfter(command.effectiveFrom()))) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    mapper.lockAccount(command.accountId());
    String adjustmentId = UUID.randomUUID().toString();
    QuotaAdjustmentRecord adjustment = new QuotaAdjustmentRecord(
      adjustmentId,
      command.accountId(),
      command.metric().name(),
      command.amount(),
      reason,
      command.relatedAttemptId(),
      command.effectiveFrom(),
      command.effectiveTo(),
      command.actorAccountId(),
      command.now()
    );
    mapper.insertAdjustment(adjustment);
    mapper.insertAdjustmentAudit(
      UUID.randomUUID().toString(), command.requestId(), adjustment
    );
    return mapper.findAdjustment(adjustmentId).orElseThrow();
  }

  @Transactional
  public boolean reconcileExpiredReservation(Instant now) {
    ExpiredReservationRecord expired = mapper.findExpiredReservationForUpdate(now).orElse(null);
    if (expired == null) {
      return false;
    }
    if ("STARTED".equals(expired.attemptStatus())) {
      mapper.failExpiredAttempt(expired.attemptId(), now);
      mapper.completeExpiredGenerationJob(expired.attemptId(), now);
    }
    mapper.releaseExpiredReservation(expired.attemptId(), now);
    return true;
  }

  private long demand(QuotaMetric metric, int maxTokensPerAttempt) {
    return switch (metric) {
      case GENERATION_COUNT, CONCURRENT_ATTEMPTS -> 1;
      case TOKEN_COUNT -> maxTokensPerAttempt;
    };
  }

  private List<EvaluatedQuotaLimit> evaluateLimits(
    String accountId,
    String quotaPlanRevisionId,
    Instant now
  ) {
    return mapper.listLimits(quotaPlanRevisionId).stream().map(limit -> {
      QuotaMetric metric = QuotaMetric.valueOf(limit.metric());
      QuotaWindow window = window(limit, now);
      QuotaConsumptionRecord consumption = mapper.consumption(
        accountId, metric.name(), window.start(), window.end(), now
      );
      return new EvaluatedQuotaLimit(limit, metric, window, consumption);
    }).toList();
  }

  private QuotaWindow window(QuotaLimitRecord limit, Instant now) {
    QuotaWindowUnit unit = QuotaWindowUnit.valueOf(limit.windowUnit());
    if (unit == QuotaWindowUnit.CONCURRENT) {
      return new QuotaWindow(null, null);
    }
    LocalDate current = now.atZone(ZoneOffset.UTC).toLocalDate();
    LocalDate base = unit == QuotaWindowUnit.DAY
      ? current
      : current.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    if (unit == QuotaWindowUnit.WEEK) {
      long weeks = java.time.temporal.ChronoUnit.WEEKS.between(EPOCH_WEEK, base);
      base = EPOCH_WEEK.plusWeeks(Math.floorDiv(weeks, limit.windowSize()) * limit.windowSize());
    } else {
      long days = java.time.temporal.ChronoUnit.DAYS.between(EPOCH_DAY, base);
      base = EPOCH_DAY.plusDays(Math.floorDiv(days, limit.windowSize()) * limit.windowSize());
    }
    LocalDate end = unit == QuotaWindowUnit.DAY
      ? base.plusDays(limit.windowSize())
      : base.plusWeeks(limit.windowSize());
    return new QuotaWindow(
      base.atStartOfDay(ZoneOffset.UTC).toInstant(),
      end.atStartOfDay(ZoneOffset.UTC).toInstant()
    );
  }

  private record QuotaWindow(Instant start, Instant end) {
  }

  private record EvaluatedQuotaLimit(
    QuotaLimitRecord definition,
    QuotaMetric metric,
    QuotaWindow window,
    QuotaConsumptionRecord consumption
  ) {
    long remaining() {
      return definition.limitAmount() + consumption.adjustment()
        - consumption.consumed() - consumption.reserved();
    }

    QuotaMeter toMeter() {
      return new QuotaMeter(
        metric,
        QuotaWindowUnit.valueOf(definition.windowUnit()),
        definition.windowSize(),
        definition.limitAmount(),
        consumption.consumed(),
        consumption.reserved(),
        consumption.adjustment(),
        Math.max(0, remaining()),
        window.start(),
        window.end()
      );
    }
  }

  public record QuotaMeter(
    QuotaMetric metric,
    QuotaWindowUnit windowUnit,
    int windowSize,
    long limit,
    long consumed,
    long reserved,
    long adjustment,
    long remaining,
    Instant windowStart,
    Instant resetAt
  ) {
  }

  public record QuotaSummary(
    String quotaPlanRevisionId,
    String planCode,
    String planName,
    Instant effectiveFrom,
    Instant effectiveTo,
    List<QuotaMeter> meters
  ) {
  }
}
