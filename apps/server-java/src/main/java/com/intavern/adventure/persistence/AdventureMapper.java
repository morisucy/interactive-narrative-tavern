package com.intavern.adventure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AdventureMapper {

  Optional<AdventureReferenceSelectionRecord> findEligibleSelection(
    @Param("accountId") String accountId,
    @Param("worldRevisionId") String worldRevisionId,
    @Param("modelProfileCode") String modelProfileCode,
    @Param("now") Instant now
  );

  void insertCharacter(CharacterInsert character);

  void insertAdventure(AdventureInsert adventure);

  Optional<AdventureRow> findOwnedAdventure(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId
  );

  List<AdventureRow> listOwnedAdventures(@Param("accountId") String accountId);

  List<AdventureOptionRecord> listAdventureOptions(
    @Param("accountId") String accountId,
    @Param("now") Instant now
  );

  Optional<AdventureRow> findOwnedAdventureForUpdate(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId
  );

  Optional<OpeningReferenceRecord> findOpeningReference(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("now") Instant now
  );

  Optional<OpeningAttemptRow> findAttemptByCommand(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("commandId") String commandId
  );

  Optional<OpeningAttemptRow> findAttempt(
    @Param("accountId") String accountId,
    @Param("attemptId") String attemptId
  );

  Optional<OpeningAttemptRow> findAttemptForUpdate(
    @Param("accountId") String accountId,
    @Param("attemptId") String attemptId
  );

  int countActiveAttempts(@Param("adventureId") String adventureId);

  java.util.Optional<String> findActiveAttemptId(@Param("adventureId") String adventureId);

  void insertOpeningAttempt(
    @Param("attemptId") String attemptId,
    @Param("adventureId") String adventureId,
    @Param("accountId") String accountId,
    @Param("commandId") String commandId,
    @Param("expectedVersion") int expectedVersion,
    @Param("modelProfileRevisionId") String modelProfileRevisionId,
    @Param("generationPolicyReleaseId") String generationPolicyReleaseId,
    @Param("now") Instant now
  );

  void insertIntentAttempt(
    @Param("attemptId") String attemptId,
    @Param("adventureId") String adventureId,
    @Param("accountId") String accountId,
    @Param("commandId") String commandId,
    @Param("expectedVersion") int expectedVersion,
    @Param("kind") String kind,
    @Param("intentType") String intentType,
    @Param("choiceId") String choiceId,
    @Param("freeText") String freeText,
    @Param("modelProfileRevisionId") String modelProfileRevisionId,
    @Param("generationPolicyReleaseId") String generationPolicyReleaseId,
    @Param("now") Instant now
  );

  void insertQuotaReservation(
    @Param("reservationId") String reservationId,
    @Param("attemptId") String attemptId,
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("quotaPlanRevisionId") String quotaPlanRevisionId,
    @Param("now") Instant now
  );

  void insertTurn(AdventureTurnInsert turn);

  int activateAdventureWithOpening(
    @Param("adventureId") String adventureId,
    @Param("expectedVersion") int expectedVersion,
    @Param("choicesJson") String choicesJson,
    @Param("snapshotJson") String snapshotJson,
    @Param("attributesAfterJson") String attributesAfterJson,
    @Param("nextStatus") String nextStatus,
    @Param("providerModel") String providerModel,
    @Param("now") Instant now
  );

  int activateAdventureWithIntent(
    @Param("adventureId") String adventureId,
    @Param("expectedVersion") int expectedVersion,
    @Param("turnNo") int turnNo,
    @Param("choicesJson") String choicesJson,
    @Param("snapshotJson") String snapshotJson,
    @Param("attributesAfterJson") String attributesAfterJson,
    @Param("nextStatus") String nextStatus,
    @Param("providerModel") String providerModel,
    @Param("now") Instant now
  );

  int markAttemptSucceeded(
    @Param("attemptId") String attemptId,
    @Param("providerModel") String providerModel,
    @Param("promptTokens") int promptTokens,
    @Param("completionTokens") int completionTokens,
    @Param("now") Instant now
  );

  int settleReservation(
    @Param("attemptId") String attemptId,
    @Param("settledTokens") int settledTokens,
    @Param("now") Instant now
  );

  void insertQuotaUsage(
    @Param("usageId") String usageId,
    @Param("reservationId") String reservationId,
    @Param("attemptId") String attemptId,
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("turnId") String turnId,
    @Param("promptTokens") int promptTokens,
    @Param("completionTokens") int completionTokens,
    @Param("now") Instant now
  );

  int markAttemptFailed(
    @Param("attemptId") String attemptId,
    @Param("status") String status,
    @Param("failureCode") String failureCode,
    @Param("failureMessage") String failureMessage,
    @Param("now") Instant now
  );

  int releaseReservation(
    @Param("attemptId") String attemptId,
    @Param("now") Instant now
  );

  int incrementProviderRequestCount(
    @Param("accountId") String accountId,
    @Param("attemptId") String attemptId,
    @Param("now") Instant now
  );

  List<AdventureTurnRow> listTurns(@Param("adventureId") String adventureId);
}
