package com.intavern.quota;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.quota.persistence.QuotaAssignmentRow;
import com.intavern.quota.persistence.QuotaGovernanceMapper;
import com.intavern.quota.persistence.QuotaLimitRecord;
import com.intavern.quota.persistence.QuotaPlanRevisionRow;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuotaGovernanceService {

  private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() { };

  private final QuotaGovernanceMapper mapper;
  private final ObjectMapper objectMapper;
  private final Clock clock;

  public QuotaGovernanceService(QuotaGovernanceMapper mapper, ObjectMapper objectMapper, Clock clock) {
    this.mapper = mapper;
    this.objectMapper = objectMapper.copy().enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public List<QuotaPlanRevisionView> listRevisions() {
    return mapper.listRevisions().stream().map(this::view).toList();
  }

  @Transactional(readOnly = true)
  public List<QuotaAssignmentRow> listAssignments(String accountId) {
    return mapper.listAssignments(accountId);
  }

  @Transactional
  public QuotaPlanRevisionView createDraft(
    String rawPlanCode,
    CreateRevisionCommand command,
    String actorAccountId,
    String requestId
  ) {
    String planCode = configurationCode(rawPlanCode);
    String planName = requireText(command.planName(), 1, 100);
    String reason = reason(command.reason());
    validateDraftShape(command);
    Instant now = clock.instant();
    String proposedPlanId = "quota-plan-" + UUID.randomUUID();
    mapper.insertPlanIfAbsent(
      proposedPlanId,
      planCode,
      planName,
      command.dailyTurnLimit(),
      command.dailyTokenLimit(),
      command.maxCharacterCount(),
      command.maxActiveAdventureCount(),
      command.canUploadCustomWorld(),
      now
    );
    String planId = mapper.lockPlanByCode(planCode);
    if (planId == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    int revisionNo = mapper.nextRevisionNo(planId);
    String revisionId = planId + "-r" + revisionNo;
    String eligibleProfilesJson = json(command.eligibleModelProfileCodes());
    String contentHash = "sha256:" + sha256(json(content(command)));
    try {
      mapper.insertRevision(
        revisionId,
        planId,
        revisionNo,
        command.dailyTurnLimit(),
        command.dailyTokenLimit(),
        command.maxCharacterCount(),
        command.maxActiveAdventureCount(),
        command.canUploadCustomWorld(),
        eligibleProfilesJson,
        contentHash,
        now
      );
      for (LimitCommand limit : command.limits()) {
        mapper.insertLimit(
          UUID.randomUUID().toString(),
          revisionId,
          limit.metric(),
          limit.windowUnit(),
          limit.windowSize(),
          limit.limitAmount(),
          now
        );
      }
    } catch (DataIntegrityViolationException exception) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    audit(actorAccountId, "QUOTA_PLAN_REVISION_CREATED", "QUOTA_PLAN_REVISION", revisionId,
      requestId, reason, "DRAFT", Map.of("planCode", planCode, "revisionNo", revisionNo), now);
    return view(requireRevision(revisionId));
  }

  @Transactional
  public QuotaPlanRevisionView validate(
    String revisionId,
    String reason,
    String actorAccountId,
    String requestId
  ) {
    QuotaPlanRevisionRow revision = requireRevision(revisionId);
    validateSemantics(revision);
    transition(revision, "DRAFT", "VALIDATED", "QUOTA_PLAN_REVISION_VALIDATED",
      reason, actorAccountId, requestId);
    return view(requireRevision(revisionId));
  }

  @Transactional
  public QuotaPlanRevisionView activate(
    String revisionId,
    String reason,
    String actorAccountId,
    String requestId,
    boolean mayRetireActiveSibling
  ) {
    return publish(
      revisionId, "VALIDATED", "QUOTA_PLAN_REVISION_ACTIVATED", reason,
      actorAccountId, requestId, mayRetireActiveSibling
    );
  }

  @Transactional
  public QuotaPlanRevisionView reactivate(
    String revisionId,
    String reason,
    String actorAccountId,
    String requestId,
    boolean mayRetireActiveSibling
  ) {
    return publish(
      revisionId, "RETIRED", "QUOTA_PLAN_REVISION_REACTIVATED", reason,
      actorAccountId, requestId, mayRetireActiveSibling
    );
  }

  @Transactional
  public QuotaPlanRevisionView retire(
    String revisionId,
    String reason,
    String actorAccountId,
    String requestId
  ) {
    String planId = mapper.lockPlanForRevision(revisionId);
    if (planId == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    QuotaPlanRevisionRow revision = requireRevision(revisionId);
    transition(revision, "ACTIVE", "RETIRED", "QUOTA_PLAN_REVISION_RETIRED",
      reason, actorAccountId, requestId);
    return view(requireRevision(revisionId));
  }

  @Transactional
  public QuotaAssignmentRow createAssignment(
    String accountId,
    AssignmentCommand command,
    String actorAccountId,
    String requestId
  ) {
    String reason = reason(command.reason());
    validatePeriod(command.effectiveFrom(), command.effectiveTo());
    if (mapper.lockAccount(accountId) == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    QuotaPlanRevisionRow revision = requireAssignableRevision(command.quotaPlanRevisionId());
    if (mapper.countAssignmentsOverlapping(accountId, command.effectiveFrom(), command.effectiveTo()) != 0) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    Instant now = clock.instant();
    String assignmentId = UUID.randomUUID().toString();
    mapper.insertAssignment(
      assignmentId, accountId, revision.quotaPlanId(), revision.revisionId(), actorAccountId,
      command.effectiveFrom(), command.effectiveTo(), now
    );
    audit(actorAccountId, "QUOTA_ASSIGNMENT_CREATED", "ACCOUNT", accountId, requestId,
      reason, "ASSIGNED", Map.of("assignmentId", assignmentId, "quotaPlanRevisionId", revision.revisionId()), now);
    return mapper.listAssignments(accountId).stream()
      .filter(assignment -> assignment.assignmentId().equals(assignmentId))
      .findFirst().orElseThrow();
  }

  @Transactional
  public QuotaAssignmentRow scheduleMigration(
    String accountId,
    MigrationCommand command,
    String actorAccountId,
    String requestId
  ) {
    String reason = reason(command.reason());
    Instant now = clock.instant();
    if (command.effectiveFrom() == null || !command.effectiveFrom().isAfter(now)) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    if (mapper.lockAccount(accountId) == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    QuotaPlanRevisionRow target = requireAssignableRevision(command.quotaPlanRevisionId());
    if (mapper.countAssignmentsStartingAtOrAfter(accountId, command.effectiveFrom()) != 0) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    QuotaAssignmentRow current = mapper.findAssignmentAt(accountId, command.effectiveFrom().minusNanos(1));
    if (current == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    if (current.quotaPlanRevisionId().equals(target.revisionId())) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    if (mapper.endAssignment(current.assignmentId(), command.effectiveFrom(), now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    String assignmentId = UUID.randomUUID().toString();
    mapper.insertAssignment(
      assignmentId, accountId, target.quotaPlanId(), target.revisionId(), actorAccountId,
      command.effectiveFrom(), null, now
    );
    audit(actorAccountId, "QUOTA_ASSIGNMENT_MIGRATION_SCHEDULED", "ACCOUNT", accountId,
      requestId, reason, "SCHEDULED", Map.of(
        "fromAssignmentId", current.assignmentId(),
        "toAssignmentId", assignmentId,
        "quotaPlanRevisionId", target.revisionId(),
        "effectiveFrom", command.effectiveFrom().toString()
      ), now);
    return mapper.listAssignments(accountId).stream()
      .filter(assignment -> assignment.assignmentId().equals(assignmentId))
      .findFirst().orElseThrow();
  }

  private QuotaPlanRevisionView publish(
    String revisionId,
    String expected,
    String action,
    String rawReason,
    String actorAccountId,
    String requestId,
    boolean mayRetireActiveSibling
  ) {
    String planId = mapper.lockPlanForRevision(revisionId);
    if (planId == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    QuotaPlanRevisionRow revision = requireRevision(revisionId);
    if (!expected.equals(revision.lifecycle())) throw new BusinessException(ErrorCode.CONFLICT);
    QuotaPlanRevisionRow active = mapper.findActiveSibling(planId, revisionId);
    Instant now = clock.instant();
    String cleanReason = reason(rawReason);
    if (active != null) {
      if (!mayRetireActiveSibling) throw new BusinessException(ErrorCode.FORBIDDEN);
      if (mapper.transitionRevision(active.revisionId(), "ACTIVE", "RETIRED", now) != 1) {
        throw new BusinessException(ErrorCode.CONFLICT);
      }
      audit(actorAccountId, "QUOTA_PLAN_REVISION_RETIRED", "QUOTA_PLAN_REVISION", active.revisionId(),
        requestId, cleanReason, "RETIRED", Map.of("replacedBy", revisionId), now);
    }
    if (mapper.transitionRevision(revisionId, expected, "ACTIVE", now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    audit(actorAccountId, action, "QUOTA_PLAN_REVISION", revisionId, requestId,
      cleanReason, "ACTIVE", Map.of("planCode", revision.planCode(), "from", expected), now);
    return view(requireRevision(revisionId));
  }

  private void transition(
    QuotaPlanRevisionRow revision,
    String expected,
    String next,
    String action,
    String rawReason,
    String actorAccountId,
    String requestId
  ) {
    if (!expected.equals(revision.lifecycle())) throw new BusinessException(ErrorCode.CONFLICT);
    Instant now = clock.instant();
    if (mapper.transitionRevision(revision.revisionId(), expected, next, now) != 1) {
      throw new BusinessException(ErrorCode.CONFLICT);
    }
    audit(actorAccountId, action, "QUOTA_PLAN_REVISION", revision.revisionId(), requestId,
      reason(rawReason), next, Map.of("planCode", revision.planCode(), "from", expected), now);
  }

  private void validateSemantics(QuotaPlanRevisionRow revision) {
    List<String> profiles = parseStrings(revision.eligibleModelProfileCodesJson());
    List<QuotaLimitRecord> limits = mapper.listRevisionLimits(revision.revisionId());
    long matchingRequiredLimits = limits.stream().filter(limit ->
      ("GENERATION_COUNT".equals(limit.metric()) && "DAY".equals(limit.windowUnit())
        && limit.windowSize() == 1 && limit.limitAmount() == revision.dailyTurnLimit())
      || ("TOKEN_COUNT".equals(limit.metric()) && "DAY".equals(limit.windowUnit())
        && limit.windowSize() == 1 && limit.limitAmount() == revision.dailyTokenLimit())
      || ("CONCURRENT_ATTEMPTS".equals(limit.metric()) && "CONCURRENT".equals(limit.windowUnit())
        && limit.windowSize() == 1)
    ).count();
    if (revision.dailyTurnLimit() <= 0 || revision.dailyTokenLimit() <= 0
      || revision.maxCharacterCount() <= 0 || revision.maxActiveAdventureCount() <= 0
      || profiles.isEmpty() || mapper.countModelProfiles(profiles) != profiles.size()
      || matchingRequiredLimits != 3) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
  }

  private void validateDraftShape(CreateRevisionCommand command) {
    if (command.eligibleModelProfileCodes() == null || command.eligibleModelProfileCodes().isEmpty()
      || command.limits() == null || command.limits().isEmpty()) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    command.eligibleModelProfileCodes().forEach(this::configurationCode);
    if (new HashSet<>(command.eligibleModelProfileCodes()).size() != command.eligibleModelProfileCodes().size()) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    Set<String> limitKeys = new HashSet<>();
    for (LimitCommand limit : command.limits()) {
      try {
        QuotaMetric.valueOf(limit.metric());
        QuotaWindowUnit unit = QuotaWindowUnit.valueOf(limit.windowUnit());
        if (limit.windowSize() <= 0 || limit.limitAmount() < 0
          || ("CONCURRENT_ATTEMPTS".equals(limit.metric())) != (unit == QuotaWindowUnit.CONCURRENT)
          || !limitKeys.add(limit.metric() + ':' + limit.windowUnit() + ':' + limit.windowSize())) {
          throw new IllegalArgumentException();
        }
      } catch (IllegalArgumentException exception) {
        throw new BusinessException(ErrorCode.VALIDATION_FAILED);
      }
    }
  }

  private QuotaPlanRevisionRow requireRevision(String revisionId) {
    QuotaPlanRevisionRow revision = mapper.findRevision(revisionId);
    if (revision == null) throw new BusinessException(ErrorCode.NOT_FOUND);
    return revision;
  }

  private QuotaPlanRevisionRow requireAssignableRevision(String revisionId) {
    QuotaPlanRevisionRow revision = requireRevision(revisionId);
    if (!"ACTIVE".equals(revision.lifecycle())) throw new BusinessException(ErrorCode.CONFLICT);
    return revision;
  }

  private QuotaPlanRevisionView view(QuotaPlanRevisionRow revision) {
    return new QuotaPlanRevisionView(
      revision.revisionId(), revision.planCode(), revision.planName(), revision.revisionNo(),
      revision.lifecycle(), revision.dailyTurnLimit(), revision.dailyTokenLimit(),
      revision.maxCharacterCount(), revision.maxActiveAdventureCount(), revision.canUploadCustomWorld(),
      parseStrings(revision.eligibleModelProfileCodesJson()), mapper.listRevisionLimits(revision.revisionId()),
      revision.contentHash(), revision.assignmentCount(), revision.validatedAt(), revision.activatedAt(),
      revision.retiredAt(), revision.createdAt(), revision.updatedAt()
    );
  }

  private Map<String, Object> content(CreateRevisionCommand command) {
    Map<String, Object> content = new LinkedHashMap<>();
    content.put("dailyTurnLimit", command.dailyTurnLimit());
    content.put("dailyTokenLimit", command.dailyTokenLimit());
    content.put("maxCharacterCount", command.maxCharacterCount());
    content.put("maxActiveAdventureCount", command.maxActiveAdventureCount());
    content.put("canUploadCustomWorld", command.canUploadCustomWorld());
    content.put("eligibleModelProfileCodes", command.eligibleModelProfileCodes());
    content.put("limits", command.limits());
    return content;
  }

  private void validatePeriod(Instant effectiveFrom, Instant effectiveTo) {
    if (effectiveFrom == null || (effectiveTo != null && !effectiveTo.isAfter(effectiveFrom))) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
  }

  private String configurationCode(String value) {
    String normalized = value == null ? "" : value.trim().toUpperCase(java.util.Locale.ROOT);
    if (!normalized.matches("[A-Z0-9][A-Z0-9._-]{0,63}")) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    return normalized;
  }

  private String requireText(String value, int min, int max) {
    String normalized = value == null ? "" : value.trim();
    if (normalized.length() < min || normalized.length() > max) {
      throw new BusinessException(ErrorCode.VALIDATION_FAILED);
    }
    return normalized;
  }

  private String reason(String value) {
    return requireText(value, 1, 500);
  }

  private List<String> parseStrings(String value) {
    try {
      return objectMapper.readValue(value, STRING_LIST);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Invalid Quota Plan profile list", exception);
    }
  }

  private String json(Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JsonProcessingException exception) {
      throw new IllegalStateException("Unable to serialize Quota Governance data", exception);
    }
  }

  private String sha256(String value) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
        .digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
  }

  private void audit(
    String actorAccountId,
    String action,
    String targetType,
    String targetId,
    String requestId,
    String reason,
    String outcome,
    Map<String, Object> facts,
    Instant createdAt
  ) {
    Map<String, Object> detail = new LinkedHashMap<>(facts);
    detail.put("reason", reason);
    detail.put("outcome", outcome);
    mapper.insertAudit(
      UUID.randomUUID().toString(), actorAccountId, action, targetType, targetId,
      requestId, json(detail), createdAt
    );
  }

  public record LimitCommand(String metric, String windowUnit, int windowSize, long limitAmount) {
  }

  public record CreateRevisionCommand(
    String planName,
    int dailyTurnLimit,
    int dailyTokenLimit,
    int maxCharacterCount,
    int maxActiveAdventureCount,
    boolean canUploadCustomWorld,
    List<String> eligibleModelProfileCodes,
    List<LimitCommand> limits,
    String reason
  ) {
  }

  public record AssignmentCommand(
    String quotaPlanRevisionId,
    Instant effectiveFrom,
    Instant effectiveTo,
    String reason
  ) {
  }

  public record MigrationCommand(String quotaPlanRevisionId, Instant effectiveFrom, String reason) {
  }

  public record QuotaPlanRevisionView(
    String revisionId,
    String planCode,
    String planName,
    int revisionNo,
    String lifecycle,
    int dailyTurnLimit,
    int dailyTokenLimit,
    int maxCharacterCount,
    int maxActiveAdventureCount,
    boolean canUploadCustomWorld,
    List<String> eligibleModelProfileCodes,
    List<QuotaLimitRecord> limits,
    String contentHash,
    long assignmentCount,
    Instant validatedAt,
    Instant activatedAt,
    Instant retiredAt,
    Instant createdAt,
    Instant updatedAt
  ) {
  }
}
