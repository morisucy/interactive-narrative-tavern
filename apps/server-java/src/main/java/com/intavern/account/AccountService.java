package com.intavern.account;

import com.intavern.account.dto.UpdateProfileRequest;
import com.intavern.account.persistence.AccountMapper;
import com.intavern.account.persistence.AccountProfileRecord;
import com.intavern.account.persistence.UsageRecord;
import com.intavern.common.error.BusinessException;
import com.intavern.common.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

  private final AccountMapper accountMapper;
  private final Clock clock;

  public AccountService(AccountMapper accountMapper, Clock clock) {
    this.accountMapper = accountMapper;
    this.clock = clock;
  }

  public AccountProfilePayload getAccount(String accountId) {
    return toAccountPayload(requireProfile(accountId));
  }

  @Transactional
  public AccountProfilePayload updateProfile(String accountId, UpdateProfileRequest request) {
    Instant updatedAt = clock.instant();
    if (request.nickname() != null) {
      if (request.nickname().length() < 2 || request.nickname().length() > 30) {
        throw new BusinessException(ErrorCode.BAD_REQUEST);
      }
      accountMapper.updateAccountNickname(accountId, request.nickname(), updatedAt);
    }
    if (request.displayName() != null || request.locale() != null || request.timezone() != null) {
      accountMapper.upsertProfile(accountId, request.displayName(), request.locale(), request.timezone(), updatedAt);
    }
    return toAccountPayload(requireProfile(accountId));
  }

  public UsagePayload todayUsage(String accountId) {
    LocalDate today = LocalDate.now(clock);
    UsageRecord usage = accountMapper.findTodayUsage(accountId, today);
    if (usage == null) {
      return new UsagePayload(0, 0, 0, today.toString());
    }
    return new UsagePayload(usage.turnCount(), usage.promptTokens(), usage.completionTokens(), usage.date().toString());
  }

  private AccountProfileRecord requireProfile(String accountId) {
    AccountProfileRecord profile = accountMapper.findProfileByAccountId(accountId);
    if (profile == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND);
    }
    return profile;
  }

  private AccountProfilePayload toAccountPayload(AccountProfileRecord record) {
    return new AccountProfilePayload(
      record.accountId(),
      record.email(),
      record.nickname(),
      record.status(),
      new ProfilePayload(record.displayName(), record.locale(), record.timezone())
    );
  }

  public record AccountProfilePayload(
    String accountId,
    String email,
    String nickname,
    String status,
    ProfilePayload profile
  ) {
  }

  public record ProfilePayload(String displayName, String locale, String timezone) {
  }

  public record UsagePayload(int turnCount, int promptTokens, int completionTokens, String date) {
  }
}
