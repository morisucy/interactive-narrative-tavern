package com.intavern.user;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.intavern.common.api.PageResponse;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import com.intavern.user.dto.UpdateProfileRequest;
import com.intavern.user.persistence.SaveSummaryRecord;
import com.intavern.user.persistence.UsageRecord;
import com.intavern.user.persistence.UserMapper;
import com.intavern.user.persistence.UserProfileRecord;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

  private final UserMapper userMapper;
  private final Clock clock;
  private final ObjectMapper objectMapper = new ObjectMapper();

  public UserService(UserMapper userMapper, Clock clock) {
    this.userMapper = userMapper;
    this.clock = clock;
  }

  public UserPayload getMe(String userId) {
    return toUserPayload(requireProfile(userId));
  }

  @Transactional
  public UserPayload updateProfile(String userId, UpdateProfileRequest request) {
    Instant updatedAt = clock.instant();
    if (request.nickname() != null) {
      if (request.nickname().length() < 2 || request.nickname().length() > 30) {
        throw new BusinessException(ErrorCode.BAD_REQUEST);
      }
      userMapper.updateUserNickname(userId, request.nickname(), updatedAt);
    }

    if (request.displayName() != null || request.locale() != null || request.timezone() != null) {
      userMapper.upsertProfile(userId, request.displayName(), request.locale(), request.timezone(), updatedAt);
    }

    return toUserPayload(requireProfile(userId));
  }

  public UsagePayload todayUsage(String userId) {
    LocalDate today = LocalDate.now(clock);
    UsageRecord usage = userMapper.findTodayUsage(userId, today);
    if (usage == null) {
      return new UsagePayload(0, 0, 0, today.toString());
    }
    return new UsagePayload(usage.turnCount(), usage.promptTokens(), usage.completionTokens(), usage.date().toString());
  }

  public PageResponse<SaveSummaryPayload> listSaves(String userId, int page, int limit) {
    Pagination pagination = normalize(page, limit);
    long total = userMapper.countSaves(userId);
    List<SaveSummaryPayload> items = userMapper
      .listSaves(userId, pagination.limit(), pagination.offset())
      .stream()
      .map(this::toSaveSummaryPayload)
      .toList();
    return new PageResponse<>(items, total, pagination.page(), pagination.limit());
  }

  private UserProfileRecord requireProfile(String userId) {
    UserProfileRecord profile = userMapper.findProfileByUserId(userId);
    if (profile == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    return profile;
  }

  private UserPayload toUserPayload(UserProfileRecord record) {
    return new UserPayload(
      record.userId(),
      record.email(),
      record.nickname(),
      record.role(),
      record.status(),
      new ProfilePayload(record.displayName(), record.locale(), record.timezone())
    );
  }

  private SaveSummaryPayload toSaveSummaryPayload(SaveSummaryRecord record) {
    return new SaveSummaryPayload(
      record.sessionId(),
      record.characterId(),
      record.characterName(),
      record.playerClass(),
      record.playerBio(),
      record.age(),
      record.gender(),
      record.personality(),
      record.origin(),
      record.worldName(),
      record.worldType(),
      record.updatedAt(),
      record.roundCount(),
      record.isFinished(),
      record.finalTitle(),
      record.finalComment(),
      record.pendingEvent(),
      json(record.pendingOptionsJson()),
      json(record.currentAttributesJson()),
      json(record.talentsJson()),
      json(record.customWorldConfigJson())
    );
  }

  private JsonNode json(String rawJson) {
    if (rawJson == null || rawJson.isBlank()) {
      return null;
    }
    try {
      return objectMapper.readTree(rawJson);
    } catch (Exception exception) {
      throw new BusinessException(ErrorCode.SYSTEM_INTERNAL_ERROR);
    }
  }

  private Pagination normalize(int page, int limit) {
    int normalizedPage = Math.max(1, page);
    int normalizedLimit = Math.max(1, Math.min(limit, 100));
    return new Pagination(normalizedPage, normalizedLimit, (normalizedPage - 1) * normalizedLimit);
  }

  private record Pagination(int page, int limit, int offset) {
  }

  public record UserPayload(
    String userId,
    String email,
    String nickname,
    String role,
    String status,
    ProfilePayload profile
  ) {
  }

  public record ProfilePayload(String displayName, String locale, String timezone) {
  }

  public record UsagePayload(int turnCount, int promptTokens, int completionTokens, String date) {
  }

  public record SaveSummaryPayload(
    String sessionId,
    String characterId,
    String characterName,
    String playerClass,
    String playerBio,
    String age,
    String gender,
    String personality,
    String origin,
    String worldName,
    String worldType,
    java.time.Instant updatedAt,
    int roundCount,
    boolean isFinished,
    String finalTitle,
    String finalComment,
    String pendingEvent,
    JsonNode pendingOptions,
    JsonNode currentAttributes,
    JsonNode talents,
    JsonNode customWorldConfig
  ) {
  }
}
