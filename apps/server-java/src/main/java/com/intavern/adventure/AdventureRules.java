package com.intavern.adventure;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Evaluates one Adventure state transition from pinned World Revision rules. */
@Component
public final class AdventureRules {

  private static final TypeReference<LinkedHashMap<String, Integer>> INTEGER_MAP = new TypeReference<>() {
  };
  private final ObjectMapper objectMapper;

  public AdventureRules(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  public RulesConfig parseConfig(JsonNode manifest) {
    JsonNode rules = manifest.path("rules");
    try {
      String ruleSet = requiredText(rules, "ruleSet");
      if (!"intavern.adventure.v1".equals(ruleSet)) {
        throw new InvalidRulesConfigurationException("unsupported Adventure Rules set");
      }
      Map<String, Integer> initialAttributes = integerMap(rules.path("initialAttributes"));
      int attributeMinimum = requiredInt(rules, "attributeMinimum");
      int attributeMaximum = requiredInt(rules, "attributeMaximum");
      int maximumChangeMagnitude = requiredInt(rules, "maximumChangeMagnitude");
      int maxTurns = requiredInt(rules, "maxTurns");
      JsonNode choices = rules.path("choices");
      int minimumChoiceCount = requiredInt(choices, "minimumCount");
      int maximumChoiceCount = requiredInt(choices, "maximumCount");
      int maximumChoiceTextLength = requiredInt(choices, "maximumTextLength");

      Map<String, Map<String, Integer>> actionEffects = new LinkedHashMap<>();
      rules.path("actionEffects").fields().forEachRemaining(entry ->
        actionEffects.put(entry.getKey(), Map.copyOf(integerMap(entry.getValue())))
      );

      List<EventRule> events = new ArrayList<>();
      for (JsonNode event : rules.path("events")) {
        events.add(new EventRule(
          requiredText(event, "code"),
          requiredText(event, "description"),
          requiredInt(event, "minimumTurn"),
          requiredInt(event, "turnInterval"),
          requiredInt(event, "cooldownTurns"),
          requiredInt(event, "weight"),
          Map.copyOf(integerMap(event.path("effects")))
        ));
      }

      List<EndingRule> endings = new ArrayList<>();
      for (JsonNode ending : rules.path("endings")) {
        endings.add(new EndingRule(
          requiredText(ending, "type"),
          requiredInt(ending, "priority"),
          optionalText(ending, "attribute"),
          optionalText(ending, "comparison"),
          ending.path("threshold").isInt() ? ending.path("threshold").intValue() : null,
          ending.path("atMaxTurns").asBoolean(false)
        ));
      }
      endings.sort(Comparator.comparingInt(EndingRule::priority).reversed());

      Set<String> talentIds = new LinkedHashSet<>();
      for (JsonNode talent : manifest.path("talents")) {
        if (!talentIds.add(requiredText(talent, "id"))) {
          throw new InvalidRulesConfigurationException("duplicate Talent id");
        }
      }

      JsonNode newGamePlusNode = rules.path("newGamePlus");
      NewGamePlusRule newGamePlus = newGamePlusNode.isMissingNode()
        ? null
        : new NewGamePlusRule(
          requiredInt(newGamePlusNode, "qualifyingAttributeThreshold"),
          requiredInt(newGamePlusNode, "attributeBonusIncrement"),
          requiredInt(newGamePlusNode, "maximumAttributeBonus"),
          optionalTextMap(newGamePlusNode.path("attributeSources")),
          optionalTextList(newGamePlusNode.path("unlockedTalentIds")),
          optionalTextMap(newGamePlusNode.path("talentSources"))
        );

      RulesConfig config = new RulesConfig(
        ruleSet,
        Collections.unmodifiableMap(new LinkedHashMap<>(initialAttributes)),
        attributeMinimum,
        attributeMaximum,
        maximumChangeMagnitude,
        maxTurns,
        minimumChoiceCount,
        maximumChoiceCount,
        maximumChoiceTextLength,
        copyNestedMap(actionEffects),
        List.copyOf(events),
        List.copyOf(endings),
        Set.copyOf(talentIds),
        newGamePlus
      );
      validateConfiguration(config);
      return config;
    } catch (InvalidRulesConfigurationException exception) {
      throw exception;
    } catch (RuntimeException exception) {
      throw new InvalidRulesConfigurationException("invalid Adventure Rules configuration", exception);
    }
  }

  public RulesConfig parseConfig(String manifestJson) {
    try {
      return parseConfig(objectMapper.readTree(manifestJson));
    } catch (Exception exception) {
      if (exception instanceof InvalidRulesConfigurationException invalid) {
        throw invalid;
      }
      throw new InvalidRulesConfigurationException("invalid World Revision manifest", exception);
    }
  }

  public void validateInitialAttributes(RulesConfig config, Map<String, Integer> attributes) {
    if (attributes == null || !attributes.keySet().equals(config.initialAttributes().keySet())) {
      throw new InvalidRuleInputException("attribute identifiers do not match the pinned World Revision");
    }
    for (Map.Entry<String, Integer> entry : attributes.entrySet()) {
      if (entry.getValue() == null
        || entry.getValue() < config.attributeMinimum()
        || entry.getValue() > config.attributeMaximum()) {
        throw new InvalidRuleInputException("attribute is outside the pinned rule bounds");
      }
    }
  }

  /** Returns Talent identifiers that may be selected during ordinary Character creation. */
  public Set<String> initialTalentIds(RulesConfig config) {
    Set<String> initial = new LinkedHashSet<>(config.talentIds());
    if (config.newGamePlus() != null) {
      initial.removeAll(config.newGamePlus().unlockedTalentIds());
    }
    return Set.copyOf(initial);
  }

  /** Rejects client-supplied Talent identifiers that are unknown or Legacy-only. */
  public void validateInitialTalents(RulesConfig config, List<String> talentIds) {
    if (talentIds == null || new HashSet<>(talentIds).size() != talentIds.size()
      || !initialTalentIds(config).containsAll(talentIds)) {
      throw new InvalidRuleInputException("Talent identifiers are not available for ordinary creation");
    }
  }

  /** Derives server-owned successor attributes from immutable source and target World Rules. */
  public LegacyBenefits deriveLegacyBenefits(
    RulesConfig source,
    RulesConfig target,
    Map<String, Integer> predecessorFinalAttributes,
    Map<String, Integer> previousAttributeBonuses
  ) {
    NewGamePlusRule rule = source.newGamePlus();
    if (rule == null) {
      throw new NewGamePlusUnavailableException("the pinned World Revision does not enable New Game Plus");
    }
    validateInitialAttributes(source, predecessorFinalAttributes);
    Map<String, Integer> previous = previousAttributeBonuses == null
      ? Map.of()
      : previousAttributeBonuses;
    if (!source.initialAttributes().keySet().containsAll(previous.keySet())) {
      throw new InvalidRuleInputException("Persisted Legacy attributes do not match the predecessor World Revision");
    }

    Map<String, String> attributeSources = legacyAttributeSources(source, target);

    Map<String, Integer> cumulative = new LinkedHashMap<>();
    Map<String, Integer> applied = new LinkedHashMap<>();
    Map<String, Integer> successor = new LinkedHashMap<>();
    for (String targetAttribute : target.initialAttributes().keySet()) {
      String sourceAttribute = attributeSources.get(targetAttribute);
      int previousBonus = previous.getOrDefault(sourceAttribute, 0);
      if (previousBonus < 0 || previousBonus > rule.maximumAttributeBonus()) {
        throw new InvalidRuleInputException("Persisted Legacy bonus is outside the pinned rule bounds");
      }
      int nextBonus = predecessorFinalAttributes.get(sourceAttribute) >= rule.qualifyingAttributeThreshold()
        ? Math.min(previousBonus + rule.attributeBonusIncrement(), rule.maximumAttributeBonus())
        : previousBonus;
      int initial = target.initialAttributes().get(targetAttribute);
      int bounded = clamp(initial + nextBonus, target.attributeMinimum(), target.attributeMaximum());
      cumulative.put(targetAttribute, nextBonus);
      applied.put(targetAttribute, bounded - initial);
      successor.put(targetAttribute, bounded);
    }
    return new LegacyBenefits(
      Map.copyOf(cumulative), Map.copyOf(applied), Map.copyOf(successor),
      legacyTalentUnlocks(source, target, rule)
    );
  }

  private List<String> legacyTalentUnlocks(
    RulesConfig source,
    RulesConfig target,
    NewGamePlusRule sourceRule
  ) {
    Map<String, String> configured = target.newGamePlus() == null
      ? Map.of()
      : target.newGamePlus().talentSources();
    Map<String, String> sourceToTarget = new LinkedHashMap<>();
    configured.forEach((targetTalent, sourceTalent) -> sourceToTarget.put(sourceTalent, targetTalent));
    Set<String> resolved = new LinkedHashSet<>();
    for (String sourceTalent : sourceRule.unlockedTalentIds()) {
      String targetTalent = target.talentIds().contains(sourceTalent)
        ? sourceTalent
        : sourceToTarget.get(sourceTalent);
      if (targetTalent == null || !target.talentIds().contains(targetTalent)) {
        throw new InvalidRuleInputException("Legacy Talent mapping is incompatible with the target World Revision");
      }
      if (!resolved.add(targetTalent)) {
        throw new InvalidRuleInputException("Legacy Talent mapping must be one-to-one");
      }
    }
    return List.copyOf(resolved);
  }

  private Map<String, String> legacyAttributeSources(RulesConfig source, RulesConfig target) {
    Map<String, String> configured = target.newGamePlus() == null
      ? Map.of()
      : target.newGamePlus().attributeSources();
    Map<String, String> resolved = new LinkedHashMap<>();
    for (String targetAttribute : target.initialAttributes().keySet()) {
      String sourceAttribute = configured.getOrDefault(targetAttribute, targetAttribute);
      if (!source.initialAttributes().containsKey(sourceAttribute)) {
        throw new InvalidRuleInputException("Legacy attribute mapping is incompatible with the target World Revision");
      }
      resolved.put(targetAttribute, sourceAttribute);
    }
    if (new HashSet<>(resolved.values()).size() != resolved.size()) {
      throw new InvalidRuleInputException("Legacy attribute mapping must be one-to-one");
    }
    return Map.copyOf(resolved);
  }

  public Evaluation evaluate(
    RulesConfig config,
    String ruleVersion,
    String actionType,
    int turnNo,
    Map<String, Integer> attributesBefore,
    List<String> proposedChoices,
    Map<String, Integer> lastEventTurns,
    int randomDraw
  ) {
    if (ruleVersion == null || ruleVersion.isBlank() || turnNo < 1 || turnNo > config.maxTurns()) {
      throw new InvalidRuleInputException("Turn is outside the pinned Adventure Rules");
    }
    validateInitialAttributes(config, attributesBefore);
    List<String> choices = validateChoices(config, proposedChoices);
    Map<String, Integer> actionEffect = config.actionEffects().get(actionType);
    if (actionEffect == null) {
      throw new InvalidRuleInputException("unsupported Turn action type");
    }

    EventRule event = selectEvent(config.events(), turnNo, lastEventTurns, randomDraw);
    Map<String, Integer> requestedChanges = new LinkedHashMap<>(actionEffect);
    if (event != null) {
      event.effects().forEach((attribute, amount) -> requestedChanges.merge(attribute, amount, Integer::sum));
    }
    Map<String, Integer> after = new LinkedHashMap<>(attributesBefore);
    Map<String, Integer> actualChanges = new LinkedHashMap<>();
    for (Map.Entry<String, Integer> change : requestedChanges.entrySet()) {
      if (!after.containsKey(change.getKey()) || Math.abs(change.getValue()) > config.maximumChangeMagnitude()) {
        throw new InvalidRulesConfigurationException("configured attribute change is invalid");
      }
      int before = after.get(change.getKey());
      int bounded = clamp(before + change.getValue(), config.attributeMinimum(), config.attributeMaximum());
      after.put(change.getKey(), bounded);
      actualChanges.put(change.getKey(), bounded - before);
    }

    String endingType = "OPENING".equals(actionType) ? null : selectEnding(config, after, turnNo);
    if (endingType != null) {
      choices = List.of();
    }
    Map<String, Object> facts = new LinkedHashMap<>();
    facts.put("ruleVersion", ruleVersion);
    facts.put("ruleSet", config.ruleSet());
    facts.put("turnNo", turnNo);
    facts.put("actionType", actionType);
    facts.put("randomDraw", randomDraw);
    facts.put("attributeChanges", Map.copyOf(actualChanges));
    if (event != null) {
      facts.put("event", Map.of(
        "code", event.code(),
        "description", event.description(),
        "effects", event.effects()
      ));
    }
    if (endingType != null) {
      facts.put("endingType", endingType);
    }
    return new Evaluation(
      ruleVersion,
      Map.copyOf(attributesBefore),
      Map.copyOf(after),
      Map.copyOf(actualChanges),
      event == null ? null : event.code(),
      event == null ? null : event.description(),
      event == null ? Map.of() : event.effects(),
      endingType,
      List.copyOf(choices),
      Map.copyOf(facts)
    );
  }

  private List<String> validateChoices(RulesConfig config, List<String> proposedChoices) {
    if (proposedChoices == null
      || proposedChoices.size() < config.minimumChoiceCount()
      || proposedChoices.size() > config.maximumChoiceCount()) {
      throw new InvalidRuleInputException("Choice count is outside the pinned rule bounds");
    }
    Set<String> distinct = new LinkedHashSet<>();
    for (String choice : proposedChoices) {
      String normalized = choice == null ? "" : choice.trim();
      if (normalized.isEmpty()
        || normalized.length() > config.maximumChoiceTextLength()
        || !distinct.add(normalized)) {
        throw new InvalidRuleInputException("Choice text is invalid");
      }
    }
    return List.copyOf(distinct);
  }

  private EventRule selectEvent(
    List<EventRule> events,
    int turnNo,
    Map<String, Integer> lastEventTurns,
    int randomDraw
  ) {
    List<EventRule> eligible = events.stream()
      .filter(event -> turnNo >= event.minimumTurn())
      .filter(event -> (turnNo - event.minimumTurn()) % event.turnInterval() == 0)
      .filter(event -> {
        Integer previous = lastEventTurns == null ? null : lastEventTurns.get(event.code());
        return previous == null || turnNo - previous > event.cooldownTurns();
      })
      .toList();
    if (eligible.isEmpty()) {
      return null;
    }
    int totalWeight = eligible.stream().mapToInt(EventRule::weight).sum();
    int bucket = Math.floorMod(randomDraw, totalWeight);
    for (EventRule event : eligible) {
      if (bucket < event.weight()) {
        return event;
      }
      bucket -= event.weight();
    }
    throw new IllegalStateException("weighted Event selection did not resolve");
  }

  private String selectEnding(RulesConfig config, Map<String, Integer> attributes, int turnNo) {
    for (EndingRule ending : config.endings()) {
      if (ending.atMaxTurns() && turnNo >= config.maxTurns()) {
        return ending.type();
      }
      if (ending.attribute() == null) {
        continue;
      }
      int value = attributes.get(ending.attribute());
      if (("LTE".equals(ending.comparison()) && value <= ending.threshold())
        || ("GTE".equals(ending.comparison()) && value >= ending.threshold())) {
        return ending.type();
      }
    }
    return null;
  }

  private void validateConfiguration(RulesConfig config) {
    Set<String> attributeIds = config.initialAttributes().keySet();
    if (attributeIds.isEmpty()
      || config.attributeMinimum() > config.attributeMaximum()
      || config.maximumChangeMagnitude() < 0
      || config.maxTurns() < 2
      || config.minimumChoiceCount() < 0
      || config.minimumChoiceCount() > config.maximumChoiceCount()
      || config.maximumChoiceTextLength() < 1) {
      throw new InvalidRulesConfigurationException("invalid Adventure Rules bounds");
    }
    validateInitialAttributes(config, config.initialAttributes());
    if (!config.actionEffects().keySet().equals(Set.of("OPENING", "OPTION", "FREE_TEXT"))) {
      throw new InvalidRulesConfigurationException("Adventure Rules must define every action type");
    }
    config.actionEffects().values().forEach(effect -> validateEffect(config, effect));
    Set<String> eventCodes = new HashSet<>();
    for (EventRule event : config.events()) {
      if (!eventCodes.add(event.code())
        || event.minimumTurn() < 1
        || event.turnInterval() < 1
        || event.cooldownTurns() < 0
        || event.weight() < 1) {
        throw new InvalidRulesConfigurationException("invalid Event rule");
      }
      validateEffect(config, event.effects());
    }
    Set<String> endingTypes = new HashSet<>();
    Set<Integer> priorities = new HashSet<>();
    for (EndingRule ending : config.endings()) {
      boolean attributeCondition = ending.attribute() != null
        && Set.of("LTE", "GTE").contains(ending.comparison())
        && ending.threshold() != null
        && attributeIds.contains(ending.attribute());
      if (!endingTypes.add(ending.type())
        || !priorities.add(ending.priority())
        || ending.atMaxTurns() == attributeCondition) {
        throw new InvalidRulesConfigurationException("invalid Ending rule");
      }
    }
    NewGamePlusRule newGamePlus = config.newGamePlus();
    if (newGamePlus != null
      && (newGamePlus.qualifyingAttributeThreshold() < config.attributeMinimum()
        || newGamePlus.qualifyingAttributeThreshold() > config.attributeMaximum()
        || newGamePlus.attributeBonusIncrement() < 1
        || newGamePlus.maximumAttributeBonus() < newGamePlus.attributeBonusIncrement()
        || (!newGamePlus.attributeSources().isEmpty()
          && !newGamePlus.attributeSources().keySet().equals(attributeIds))
        || new HashSet<>(newGamePlus.attributeSources().values()).size()
          != newGamePlus.attributeSources().size()
        || new HashSet<>(newGamePlus.unlockedTalentIds()).size()
          != newGamePlus.unlockedTalentIds().size()
        || !config.talentIds().containsAll(newGamePlus.unlockedTalentIds())
        || !config.talentIds().containsAll(newGamePlus.talentSources().keySet())
        || new HashSet<>(newGamePlus.talentSources().values()).size()
          != newGamePlus.talentSources().size())) {
      throw new InvalidRulesConfigurationException("invalid New Game Plus rule");
    }
  }

  private void validateEffect(RulesConfig config, Map<String, Integer> effect) {
    for (Map.Entry<String, Integer> change : effect.entrySet()) {
      if (!config.initialAttributes().containsKey(change.getKey())
        || change.getValue() == null
        || Math.abs(change.getValue()) > config.maximumChangeMagnitude()) {
        throw new InvalidRulesConfigurationException("invalid configured attribute effect");
      }
    }
  }

  private Map<String, Integer> integerMap(JsonNode node) {
    if (!node.isObject()) {
      throw new InvalidRulesConfigurationException("expected attribute map");
    }
    return objectMapper.convertValue(node, INTEGER_MAP);
  }

  private String requiredText(JsonNode node, String field) {
    JsonNode value = node.path(field);
    if (!value.isTextual() || value.textValue().isBlank()) {
      throw new InvalidRulesConfigurationException("missing " + field);
    }
    return value.textValue();
  }

  private String optionalText(JsonNode node, String field) {
    return node.path(field).isTextual() ? node.path(field).textValue() : null;
  }

  private Map<String, String> optionalTextMap(JsonNode node) {
    if (node.isMissingNode()) return Map.of();
    if (!node.isObject()) throw new InvalidRulesConfigurationException("expected text map");
    Map<String, String> values = new LinkedHashMap<>();
    node.fields().forEachRemaining(entry -> {
      if (!entry.getValue().isTextual() || entry.getValue().textValue().isBlank()) {
        throw new InvalidRulesConfigurationException("invalid text map value");
      }
      values.put(entry.getKey(), entry.getValue().textValue());
    });
    return Map.copyOf(values);
  }

  private List<String> optionalTextList(JsonNode node) {
    if (node.isMissingNode()) return List.of();
    if (!node.isArray()) throw new InvalidRulesConfigurationException("expected text list");
    List<String> values = new ArrayList<>();
    for (JsonNode value : node) {
      if (!value.isTextual() || value.textValue().isBlank()) {
        throw new InvalidRulesConfigurationException("invalid text list value");
      }
      values.add(value.textValue());
    }
    return List.copyOf(values);
  }

  private int requiredInt(JsonNode node, String field) {
    JsonNode value = node.path(field);
    if (!value.isIntegralNumber()) {
      throw new InvalidRulesConfigurationException("missing " + field);
    }
    return value.intValue();
  }

  private int clamp(int value, int minimum, int maximum) {
    return Math.max(minimum, Math.min(maximum, value));
  }

  private Map<String, Map<String, Integer>> copyNestedMap(Map<String, Map<String, Integer>> source) {
    Map<String, Map<String, Integer>> copy = new LinkedHashMap<>();
    source.forEach((key, value) -> copy.put(key, Map.copyOf(value)));
    return Map.copyOf(copy);
  }

  public record RulesConfig(
    String ruleSet,
    Map<String, Integer> initialAttributes,
    int attributeMinimum,
    int attributeMaximum,
    int maximumChangeMagnitude,
    int maxTurns,
    int minimumChoiceCount,
    int maximumChoiceCount,
    int maximumChoiceTextLength,
    Map<String, Map<String, Integer>> actionEffects,
    List<EventRule> events,
    List<EndingRule> endings,
    Set<String> talentIds,
    NewGamePlusRule newGamePlus
  ) {
  }

  public record EventRule(
    String code,
    String description,
    int minimumTurn,
    int turnInterval,
    int cooldownTurns,
    int weight,
    Map<String, Integer> effects
  ) {
  }

  public record EndingRule(
    String type,
    int priority,
    String attribute,
    String comparison,
    Integer threshold,
    boolean atMaxTurns
  ) {
  }

  public record NewGamePlusRule(
    int qualifyingAttributeThreshold,
    int attributeBonusIncrement,
    int maximumAttributeBonus,
    Map<String, String> attributeSources,
    List<String> unlockedTalentIds,
    Map<String, String> talentSources
  ) {
  }

  public record LegacyBenefits(
    Map<String, Integer> cumulativeAttributeBonuses,
    Map<String, Integer> appliedAttributeBonuses,
    Map<String, Integer> successorInitialAttributes,
    List<String> unlockedTalentIds
  ) {
  }

  public record Evaluation(
    String ruleVersion,
    Map<String, Integer> attributesBefore,
    Map<String, Integer> attributesAfter,
    Map<String, Integer> attributeChanges,
    String eventCode,
    String eventDescription,
    Map<String, Integer> eventEffects,
    String endingType,
    List<String> choices,
    Map<String, Object> facts
  ) {
    public boolean ended() {
      return endingType != null;
    }
  }

  public static final class InvalidRuleInputException extends RuntimeException {
    public InvalidRuleInputException(String message) {
      super(message);
    }
  }

  public static final class InvalidRulesConfigurationException extends RuntimeException {
    public InvalidRulesConfigurationException(String message) {
      super(message);
    }

    public InvalidRulesConfigurationException(String message, Throwable cause) {
      super(message, cause);
    }
  }

  public static final class NewGamePlusUnavailableException extends RuntimeException {
    public NewGamePlusUnavailableException(String message) {
      super(message);
    }
  }
}
