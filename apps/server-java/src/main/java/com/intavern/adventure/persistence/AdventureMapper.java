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

  boolean isWorldSafetyBlocked(@Param("worldRevisionId") String worldRevisionId);

  Optional<String> lockWorldRevision(@Param("worldRevisionId") String worldRevisionId);

  Optional<String> lockAdventureWorldRevision(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId
  );

  Optional<String> lockAttemptWorldRevision(
    @Param("accountId") String accountId,
    @Param("attemptId") String attemptId
  );

  void insertCharacter(CharacterInsert character);

  void insertAdventure(AdventureInsert adventure);

  Optional<AdventureLegacyRecord> findLegacyByPredecessor(
    @Param("accountId") String accountId,
    @Param("predecessorAdventureId") String predecessorAdventureId
  );

  Optional<AdventureLegacyRecord> findLegacyBySuccessor(
    @Param("accountId") String accountId,
    @Param("successorAdventureId") String successorAdventureId
  );

  Optional<AdventureLegacyContextRecord> findLegacyContext(
    @Param("adventureId") String adventureId
  );

  void insertAdventureLegacy(
    @Param("legacyId") String legacyId,
    @Param("accountId") String accountId,
    @Param("predecessorAdventureId") String predecessorAdventureId,
    @Param("successorAdventureId") String successorAdventureId,
    @Param("commandId") String commandId,
    @Param("requestHash") String requestHash,
    @Param("cycleNo") int cycleNo,
    @Param("sourceWorldRevisionId") String sourceWorldRevisionId,
    @Param("targetWorldRevisionId") String targetWorldRevisionId,
    @Param("sourceRuleSet") String sourceRuleSet,
    @Param("targetRuleSet") String targetRuleSet,
    @Param("derivedFactsJson") String derivedFactsJson,
    @Param("now") Instant now
  );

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

  Optional<String> findEligibleModelProfileId(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("modelProfileCode") String modelProfileCode,
    @Param("now") Instant now
  );

  int updatePreferredModelProfile(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("expectedVersion") int expectedVersion,
    @Param("modelProfileId") String modelProfileId,
    @Param("now") Instant now
  );

  Optional<OpeningReferenceRecord> findOpeningReference(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("now") Instant now
  );

  Optional<GenerationAttemptRow> findAttemptByCommand(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("commandId") String commandId
  );

  Optional<GenerationAttemptRow> findAttempt(
    @Param("accountId") String accountId,
    @Param("attemptId") String attemptId
  );

  Optional<GenerationAttemptRow> findAttemptForUpdate(
    @Param("accountId") String accountId,
    @Param("attemptId") String attemptId
  );

  Optional<GenerationAttemptRow> findAttemptSystem(@Param("attemptId") String attemptId);

  Optional<GenerationAttemptRow> findAttemptByCommandForUpdate(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId,
    @Param("commandId") String commandId
  );

  Optional<GenerationAttemptRow> findAttemptByCommandForSupportForUpdate(
    @Param("adventureId") String adventureId,
    @Param("commandId") String commandId
  );

  Optional<GenerationAttemptRow> findActiveAttempt(
    @Param("accountId") String accountId,
    @Param("adventureId") String adventureId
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
    @Param("ephemeralModelProfileRevisionId") String ephemeralModelProfileRevisionId,
    @Param("generationPolicyReleaseId") String generationPolicyReleaseId,
    @Param("promptSnapshot") String promptSnapshot,
    @Param("requestTraceId") String requestTraceId,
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
    @Param("ephemeralModelProfileRevisionId") String ephemeralModelProfileRevisionId,
    @Param("generationPolicyReleaseId") String generationPolicyReleaseId,
    @Param("promptSnapshot") String promptSnapshot,
    @Param("requestTraceId") String requestTraceId,
    @Param("now") Instant now
  );

  void insertCustomWorldAttempt(
    @Param("attemptId") String attemptId,
    @Param("accountId") String accountId,
    @Param("commandId") String commandId,
    @Param("modelProfileRevisionId") String modelProfileRevisionId,
    @Param("ephemeralModelProfileRevisionId") String ephemeralModelProfileRevisionId,
    @Param("generationPolicyReleaseId") String generationPolicyReleaseId,
    @Param("promptSnapshot") String promptSnapshot,
    @Param("requestTraceId") String requestTraceId,
    @Param("now") Instant now
  );

  void insertGenerationJob(
    @Param("jobId") String jobId,
    @Param("attemptId") String attemptId,
    @Param("now") Instant now
  );

  Optional<GenerationJobRow> findClaimableJobForAttempt(
    @Param("attemptId") String attemptId,
    @Param("now") Instant now
  );

  Optional<GenerationJobRow> findNextClaimableJob(
    @Param("readyBefore") Instant readyBefore,
    @Param("now") Instant now
  );

  int markGenerationJobClaimed(
    @Param("jobId") String jobId,
    @Param("leaseOwner") String leaseOwner,
    @Param("leaseExpiresAt") Instant leaseExpiresAt,
    @Param("now") Instant now
  );

  int markGenerationJobCompleted(
    @Param("attemptId") String attemptId,
    @Param("leaseOwner") String leaseOwner,
    @Param("now") Instant now
  );

  int markCancelledGenerationJobCompleted(
    @Param("attemptId") String attemptId,
    @Param("now") Instant now
  );

  Optional<String> lockValidGenerationJobLease(
    @Param("attemptId") String attemptId,
    @Param("leaseOwner") String leaseOwner,
    @Param("now") Instant now
  );

  int recordGenerationJobError(
    @Param("attemptId") String attemptId,
    @Param("leaseOwner") String leaseOwner,
    @Param("errorCode") String errorCode,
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

  int markAttemptCancelled(
    @Param("attemptId") String attemptId,
    @Param("now") Instant now
  );

  int incrementProviderRequestCount(
    @Param("accountId") String accountId,
    @Param("attemptId") String attemptId,
    @Param("maxProviderRequests") int maxProviderRequests,
    @Param("now") Instant now
  );

  String findGenerationPolicyRulesForAttempt(@Param("attemptId") String attemptId);

  ProviderRequestContext findProviderRequestContext(
    @Param("accountId") String accountId,
    @Param("attemptId") String attemptId
  );

  void insertProviderRequest(
    @Param("attemptId") String attemptId,
    @Param("requestNo") int requestNo,
    @Param("modelProfileRevisionId") String modelProfileRevisionId,
    @Param("ephemeralModelProfileRevisionId") String ephemeralModelProfileRevisionId,
    @Param("providerRouteCode") String providerRouteCode,
    @Param("now") Instant now
  );

  int markProviderRequestReceived(
    @Param("attemptId") String attemptId,
    @Param("requestNo") int requestNo,
    @Param("rawResponseText") String rawResponseText,
    @Param("providerModel") String providerModel,
    @Param("promptTokens") int promptTokens,
    @Param("completionTokens") int completionTokens,
    @Param("now") Instant now
  );

  Optional<ProviderRequestRow> findLatestProviderRequest(@Param("attemptId") String attemptId);

  int markProviderRequestStarted(
    @Param("attemptId") String attemptId,
    @Param("requestNo") int requestNo,
    @Param("now") Instant now
  );

  int markProviderRequestFailed(
    @Param("attemptId") String attemptId,
    @Param("requestNo") int requestNo,
    @Param("status") String status,
    @Param("failureCode") String failureCode,
    @Param("now") Instant now
  );

  int markProviderRequestAccepted(
    @Param("attemptId") String attemptId,
    @Param("requestNo") int requestNo,
    @Param("now") Instant now
  );

  int cancelProviderRequests(
    @Param("attemptId") String attemptId,
    @Param("now") Instant now
  );

  int abandonProviderRequest(
    @Param("attemptId") String attemptId,
    @Param("requestNo") int requestNo,
    @Param("failureCode") String failureCode,
    @Param("now") Instant now
  );

  List<AdventureTurnRow> listTurns(@Param("adventureId") String adventureId);
}
