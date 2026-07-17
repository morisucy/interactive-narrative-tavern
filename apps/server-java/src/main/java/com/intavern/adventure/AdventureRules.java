package com.intavern.adventure;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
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

      RulesConfig config = new RulesConfig(
        ruleSet,
        Map.copyOf(initialAttributes),
        attributeMinimum,
        attributeMaximum,
        maximumChangeMagnitude,
        maxTurns,
        minimumChoiceCount,
        maximumChoiceCount,
        maximumChoiceTextLength,
        copyNestedMap(actionEffects),
        List.copyOf(events),
        List.copyOf(endings)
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
    List<EndingRule> endings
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
}
