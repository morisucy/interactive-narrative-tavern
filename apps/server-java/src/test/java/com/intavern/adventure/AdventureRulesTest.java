package com.intavern.adventure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class AdventureRulesTest {

  private final AdventureRules rules = new AdventureRules(new ObjectMapper());
  private final AdventureRules.RulesConfig config = loadEmberfallRules();

  @Test
  void validatesInitialAttributesAgainstThePinnedWorldRules() {
    assertThatThrownBy(() -> rules.validateInitialAttributes(
      config,
      Map.of("resolve", 3, "insight", 3, "unknown", 3)
    )).isInstanceOf(AdventureRules.InvalidRuleInputException.class);

    assertThatThrownBy(() -> rules.validateInitialAttributes(
      config,
      Map.of("resolve", 3, "insight", 3, "vitality", 11)
    )).isInstanceOf(AdventureRules.InvalidRuleInputException.class);
  }

  @Test
  void keepsLegacyOnlyTalentsOutOfOrdinaryCharacterCreation() {
    AdventureRules.RulesConfig versioned = rules.parseConfig(loadManifest("emberfall-v2.json"));

    assertThat(rules.initialTalentIds(versioned)).isEmpty();
    assertThatThrownBy(() -> rules.validateInitialTalents(versioned, List.of("legacy-wayfinder")))
      .isInstanceOf(AdventureRules.InvalidRuleInputException.class);
    rules.validateInitialTalents(versioned, List.of());
  }

  @Test
  void appliesOnlyConfiguredEffectsAndRecordsTheActualBoundedChange() {
    AdventureRules.Evaluation result = rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPTION",
      2,
      Map.of("resolve", 10, "insight", 3, "vitality", 3),
      List.of("Continue onward"),
      Map.of(),
      0
    );

    assertThat(result.attributesAfter()).containsEntry("resolve", 10);
    assertThat(result.attributeChanges()).containsEntry("resolve", 0);
    assertThat(result.attributesAfter()).containsEntry("insight", 3);
  }

  @Test
  void rejectsDuplicateAndOversizedCandidateChoices() {
    assertThatThrownBy(() -> rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPTION",
      2,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("Continue", " Continue "),
      Map.of(),
      0
    )).isInstanceOf(AdventureRules.InvalidRuleInputException.class);

    assertThatThrownBy(() -> rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPTION",
      2,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("x".repeat(301)),
      Map.of(),
      0
    )).isInstanceOf(AdventureRules.InvalidRuleInputException.class);
  }

  @Test
  void rejectsChoiceCountsAndTurnNumbersOutsideTheConfiguredBounds() {
    assertThatThrownBy(() -> rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPTION",
      2,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of(),
      Map.of(),
      0
    )).isInstanceOf(AdventureRules.InvalidRuleInputException.class);
    assertThatThrownBy(() -> rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPTION",
      2,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("1", "2", "3", "4", "5", "6", "7"),
      Map.of(),
      0
    )).isInstanceOf(AdventureRules.InvalidRuleInputException.class);
    assertThatThrownBy(() -> rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPTION",
      0,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("Continue"),
      Map.of(),
      0
    )).isInstanceOf(AdventureRules.InvalidRuleInputException.class);
    assertThatThrownBy(() -> rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPTION",
      13,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("Continue"),
      Map.of(),
      0
    )).isInstanceOf(AdventureRules.InvalidRuleInputException.class);
  }

  @Test
  void openingNeverEndsBeforeTheAdventureBecomesActive() {
    AdventureRules.Evaluation opening = rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPENING",
      1,
      Map.of("resolve", 10, "insight", 10, "vitality", 0),
      List.of("Begin"),
      Map.of(),
      0
    );

    assertThat(opening.endingType()).isNull();
    assertThat(opening.choices()).containsExactly("Begin");
  }

  @Test
  void maxTurnEndingAppliesWhenNoHigherPriorityEndingMatches() {
    AdventureRules.Evaluation result = rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPTION",
      12,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("Walk beyond the border"),
      Map.of(),
      0
    );

    assertThat(result.endingType()).isEqualTo("WANDERER");
  }

  @Test
  void rejectsConfiguredEffectsBeyondTheMaximumChangeMagnitude() {
    var manifest = loadEmberfallManifest();
    ((com.fasterxml.jackson.databind.node.ObjectNode) manifest.at("/rules/actionEffects/OPTION"))
      .put("resolve", 3);

    assertThatThrownBy(() -> rules.parseConfig(manifest))
      .isInstanceOf(AdventureRules.InvalidRulesConfigurationException.class);
  }

  @Test
  void selectsEligibleEventsByConfiguredWeightUsingControlledRandomness() {
    AdventureRules.Evaluation firstBucket = rules.evaluate(
      config,
      "world-emberfall-r1",
      "FREE_TEXT",
      3,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("Seek shelter"),
      Map.of(),
      0
    );
    AdventureRules.Evaluation secondBucket = rules.evaluate(
      config,
      "world-emberfall-r1",
      "FREE_TEXT",
      3,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("Seek shelter"),
      Map.of(),
      2
    );

    assertThat(firstBucket.eventCode()).isEqualTo("EMBER_WIND");
    assertThat(firstBucket.attributesAfter()).containsEntry("vitality", 2);
    assertThat(secondBucket.eventCode()).isEqualTo("GUIDING_EMBER");
    assertThat(secondBucket.attributesAfter()).containsEntry("insight", 5);
  }

  @Test
  void excludesAnEventUntilItsOwnCooldownExpires() {
    AdventureRules.Evaluation result = rules.evaluate(
      config,
      "world-emberfall-r1",
      "FREE_TEXT",
      6,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("Follow the light"),
      Map.of("EMBER_WIND", 5),
      0
    );

    assertThat(result.eventCode()).isEqualTo("GUIDING_EMBER");
  }

  @Test
  void endingPrecedenceIsConfiguredAndClearsFurtherChoices() {
    AdventureRules.Evaluation result = rules.evaluate(
      config,
      "world-emberfall-r1",
      "OPTION",
      12,
      Map.of("resolve", 9, "insight", 10, "vitality", 0),
      List.of("Stand at the gate"),
      Map.of(),
      0
    );

    assertThat(result.endingType()).isEqualTo("FALLEN");
    assertThat(result.choices()).isEmpty();
  }

  @Test
  void replayWithCommittedInputsAndRandomDrawProducesIdenticalFacts() {
    AdventureRules.Evaluation first = rules.evaluate(
      config,
      "world-emberfall-r1",
      "FREE_TEXT",
      3,
      Map.of("resolve", 3, "insight", 3, "vitality", 3),
      List.of("Seek shelter", "Watch the ridge"),
      Map.of(),
      2
    );
    AdventureRules.Evaluation replay = rules.evaluate(
      config,
      "world-emberfall-r1",
      "FREE_TEXT",
      3,
      first.attributesBefore(),
      List.of("Seek shelter", "Watch the ridge"),
      Map.of(),
      2
    );

    assertThat(replay).isEqualTo(first);
    assertThat(first.facts()).containsEntry("randomDraw", 2);
  }

  @Test
  void derivesCumulativeLegacyBenefitsFromThePinnedSourceRules() {
    AdventureRules.RulesConfig versioned = rules.parseConfig(loadManifest("emberfall-v2.json"));

    AdventureRules.LegacyBenefits benefits = rules.deriveLegacyBenefits(
      versioned,
      versioned,
      Map.of("resolve", 7, "insight", 6, "vitality", 10),
      Map.of("resolve", 1, "insight", 2, "vitality", 0)
    );

    assertThat(benefits.cumulativeAttributeBonuses()).containsExactlyInAnyOrderEntriesOf(
      Map.of("resolve", 2, "insight", 2, "vitality", 1)
    );
    assertThat(benefits.appliedAttributeBonuses()).containsExactlyInAnyOrderEntriesOf(
      Map.of("resolve", 2, "insight", 2, "vitality", 1)
    );
    assertThat(benefits.successorInitialAttributes()).containsExactlyInAnyOrderEntriesOf(
      Map.of("resolve", 5, "insight", 5, "vitality", 4)
    );
    assertThat(benefits.unlockedTalentIds()).containsExactly("legacy-wayfinder");
  }

  @Test
  void mapsLegacyBenefitsIntoADifferentWorldAttributeModel() {
    AdventureRules.RulesConfig source = rules.parseConfig(loadManifest("emberfall-v2.json"));
    AdventureRules.RulesConfig target = new AdventureRules.RulesConfig(
      source.ruleSet(),
      Map.of("courage", 2, "perception", 4, "endurance", 1),
      source.attributeMinimum(), source.attributeMaximum(), source.maximumChangeMagnitude(), source.maxTurns(),
      source.minimumChoiceCount(), source.maximumChoiceCount(), source.maximumChoiceTextLength(),
      source.actionEffects(), source.events(), source.endings(), Set.of("pathfinder"),
      new AdventureRules.NewGamePlusRule(
        7, 1, 3,
        Map.of("courage", "resolve", "perception", "insight", "endurance", "vitality"),
        List.of(),
        Map.of("pathfinder", "legacy-wayfinder")
      )
    );

    AdventureRules.LegacyBenefits benefits = rules.deriveLegacyBenefits(
      source,
      target,
      Map.of("resolve", 7, "insight", 6, "vitality", 10),
      Map.of("resolve", 1, "insight", 2, "vitality", 0)
    );

    assertThat(benefits.successorInitialAttributes()).containsExactlyInAnyOrderEntriesOf(
      Map.of("courage", 4, "perception", 6, "endurance", 2)
    );
    assertThat(benefits.unlockedTalentIds()).containsExactly("pathfinder");
  }

  @Test
  void rejectsLegacyTalentMappingsThatResolveMultipleSourcesToOneTarget() {
    AdventureRules.RulesConfig base = rules.parseConfig(loadManifest("emberfall-v2.json"));
    AdventureRules.RulesConfig source = new AdventureRules.RulesConfig(
      base.ruleSet(), base.initialAttributes(), base.attributeMinimum(), base.attributeMaximum(),
      base.maximumChangeMagnitude(), base.maxTurns(), base.minimumChoiceCount(), base.maximumChoiceCount(),
      base.maximumChoiceTextLength(), base.actionEffects(), base.events(), base.endings(),
      Set.of("legacy-wayfinder", "scout"),
      new AdventureRules.NewGamePlusRule(
        7, 1, 3, Map.of(), List.of("legacy-wayfinder", "scout"), Map.of()
      )
    );
    AdventureRules.RulesConfig target = new AdventureRules.RulesConfig(
      base.ruleSet(), base.initialAttributes(), base.attributeMinimum(), base.attributeMaximum(),
      base.maximumChangeMagnitude(), base.maxTurns(), base.minimumChoiceCount(), base.maximumChoiceCount(),
      base.maximumChoiceTextLength(), base.actionEffects(), base.events(), base.endings(),
      Set.of("legacy-wayfinder"),
      new AdventureRules.NewGamePlusRule(
        7, 1, 3, Map.of(), List.of(), Map.of("legacy-wayfinder", "scout")
      )
    );

    assertThatThrownBy(() -> rules.deriveLegacyBenefits(
      source,
      target,
      Map.of("resolve", 7, "insight", 6, "vitality", 10),
      Map.of()
    ))
      .isInstanceOf(AdventureRules.InvalidRuleInputException.class)
      .hasMessageContaining("one-to-one");
  }

  @Test
  void capsLegacyBenefitsAndRejectsWorldRevisionsWithoutVersionedRules() {
    AdventureRules.RulesConfig versioned = rules.parseConfig(loadManifest("emberfall-v2.json"));
    AdventureRules.LegacyBenefits capped = rules.deriveLegacyBenefits(
      versioned,
      versioned,
      Map.of("resolve", 10, "insight", 10, "vitality", 10),
      Map.of("resolve", 3, "insight", 3, "vitality", 3)
    );

    assertThat(capped.cumulativeAttributeBonuses()).containsOnly(
      org.assertj.core.api.Assertions.entry("resolve", 3),
      org.assertj.core.api.Assertions.entry("insight", 3),
      org.assertj.core.api.Assertions.entry("vitality", 3)
    );
    assertThatThrownBy(() -> rules.deriveLegacyBenefits(
      config,
      versioned,
      Map.of("resolve", 10, "insight", 10, "vitality", 10),
      Map.of()
    )).isInstanceOf(AdventureRules.NewGamePlusUnavailableException.class);
  }

  private AdventureRules.RulesConfig loadEmberfallRules() {
    return rules.parseConfig(loadEmberfallManifest());
  }

  private com.fasterxml.jackson.databind.node.ObjectNode loadEmberfallManifest() {
    return loadManifest("emberfall-v1.json");
  }

  private com.fasterxml.jackson.databind.node.ObjectNode loadManifest(String fileName) {
    try (var input = new ClassPathResource("reference/worlds/" + fileName).getInputStream()) {
      return (com.fasterxml.jackson.databind.node.ObjectNode) new ObjectMapper().readTree(input);
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }
}
