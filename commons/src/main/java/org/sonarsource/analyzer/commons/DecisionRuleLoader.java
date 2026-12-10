/*
 * SonarSource Analyzers Commons
 * Copyright (C) SonarSource Sàrl
 * mailto:info AT sonarsource DOT com
 *
 * You can redistribute and/or modify this program under the terms of
 * the Sonar Source-Available License Version 1, as published by SonarSource Sàrl.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the Sonar Source-Available License for more details.
 *
 * You should have received a copy of the Sonar Source-Available License
 * along with this program; if not, see https://sonarsource.com/license/ssal/
 */
package org.sonarsource.analyzer.commons;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRepository;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRule;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.Policy;

/**
 * Declares the decision rules whose {@code <rule key>.json} metadata carries a top-level {@code decision} object.
 * <p>
 * Only use it when the runtime API is 14.5 or later: {@link DecisionRulesDefinition} does not exist on older engines.
 */
public class DecisionRuleLoader {

  private final String resourceFolder;
  private final JsonParser jsonParser = new JsonParser();

  /**
   * @param resourceFolder the folder of the rule metadata, for example {@code org/sonar/l10n/java/rules/java}
   */
  public DecisionRuleLoader(String resourceFolder) {
    this.resourceFolder = resourceFolder;
  }

  /**
   * Adds to {@code repository} the decision of each rule whose metadata file has a {@code decision} object, as
   * {@link RuleMetadataLoader#addRulesByRuleKey} adds rules to a rules repository. A rule whose metadata has no {@code decision} key is
   * skipped. Missing or unreadable metadata files and invalid {@code decision} definitions throw {@link IllegalStateException}. The caller
   * calls {@link NewDecisionRepository#done()} once it has added all its decision rules.
   */
  public void addDecisionRulesByRuleKey(NewDecisionRepository repository, List<String> ruleKeys) {
    for (String ruleKey : ruleKeys) {
      addDecisionRuleByRuleKey(repository, ruleKey);
    }
  }

  @SuppressWarnings("unchecked")
  private void addDecisionRuleByRuleKey(NewDecisionRepository repository, String ruleKey) {
    Map<String, Object> metadata = RuleMetadataLoader.readMetadata(resourceFolder, ruleKey, jsonParser);
    if (!metadata.containsKey("decision")) {
      return;
    }
    Object rawDecision = metadata.get("decision");
    if (!(rawDecision instanceof Map<?, ?>)) {
      throw new IllegalStateException("Invalid decision metadata for rule " + ruleKey + ": 'decision' must be an object");
    }
    parseDecision((Map<String, Object>) rawDecision, ruleKey).declare(repository.createRule(ruleKey));
  }

  private static Decision parseDecision(Map<String, Object> decision, String ruleKey) {
    Number rawVersion = get(decision, "version", Number.class, ruleKey);
    check((rawVersion instanceof Long || rawVersion instanceof Integer) && rawVersion.longValue() == rawVersion.intValue(),
      "'version' must be an integer", ruleKey);
    int version = rawVersion.intValue();
    check(version > 0, "'version' must be positive", ruleKey);
    String question = notBlank(get(decision, "question", String.class, ruleKey), "'question'", ruleKey);
    String instructions = notBlank(get(decision, "instructions", String.class, ruleKey), "'instructions'", ruleKey);
    Policy policy = parsePolicy(get(decision, "policy", String.class, ruleKey), ruleKey);
    Map<String, String> facts = new LinkedHashMap<>();
    get(decision, "facts", Map.class, ruleKey).forEach((name, fact) -> {
      check(fact instanceof Map<?, ?>, "fact '" + name + "' must be an object", ruleKey);
      facts.put(
        notBlank((String) name, "a fact name", ruleKey),
        notBlank(get((Map<?, ?>) fact, "description", String.class, ruleKey), "the description of fact '" + name + "'", ruleKey));
    });
    check(!facts.isEmpty(), "'facts' must not be empty", ruleKey);
    List<String> keyFacts = null;
    if (decision.containsKey("keyFacts")) {
      List<?> rawKeyFacts = get(decision, "keyFacts", List.class, ruleKey);
      keyFacts = new ArrayList<>();
      for (Object keyFact : rawKeyFacts) {
        check(keyFact instanceof String, "'keyFacts' entries must be strings", ruleKey);
        keyFacts.add((String) keyFact);
      }
      check(!keyFacts.isEmpty(), "'keyFacts' must not be empty", ruleKey);
      check(new HashSet<>(keyFacts).size() == keyFacts.size(), "'keyFacts' must not contain duplicates", ruleKey);
      check(facts.keySet().containsAll(keyFacts), "'keyFacts' must be declared facts", ruleKey);
    }
    Double threshold = null;
    if (decision.containsKey("confidenceThresholdOverride")) {
      threshold = get(decision, "confidenceThresholdOverride", Number.class, ruleKey).doubleValue();
      check(threshold > 0 && threshold <= 1, "'confidenceThresholdOverride' must be in (0, 1]", ruleKey);
    }
    return new Decision(version, question, instructions, policy, facts, keyFacts, threshold);
  }

  private static Policy parsePolicy(String value, String ruleKey) {
    try {
      return Policy.valueOf(value.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException(
        "Invalid decision metadata for rule " + ruleKey + ": 'policy' must be one of " + Arrays.toString(Policy.values()), e);
    }
  }

  private static String notBlank(String value, String name, String ruleKey) {
    check(!value.isBlank(), name + " must not be blank", ruleKey);
    return value;
  }

  private static void check(boolean condition, String message, String ruleKey) {
    if (!condition) {
      throw new IllegalStateException("Invalid decision metadata for rule " + ruleKey + ": " + message);
    }
  }

  // Everything is parsed and validated into this record before the first call on the repository, so that an invalid decision never leaves a
  // half-declared rule behind.
  private record Decision(int version, String question, String instructions, Policy policy, Map<String, String> facts,
    @Nullable List<String> keyFacts, @Nullable Double threshold) {

    void declare(NewDecisionRule rule) {
      rule.setVersion(version).setQuestion(question).setInstructions(instructions).setPolicy(policy);
      facts.forEach(rule::addFact);
      if (keyFacts != null) {
        rule.setKeyFacts(keyFacts.toArray(String[]::new));
      }
      if (threshold != null) {
        rule.setConfidenceThresholdOverride(threshold);
      }
    }
  }

  private static <T> T get(Map<?, ?> json, String name, Class<T> type, String ruleKey) {
    Object value = json.get(name);
    if (!type.isInstance(value)) {
      throw new IllegalStateException(
        "Invalid decision metadata for rule " + ruleKey + ": '" + name + "' must be a " + type.getSimpleName().toLowerCase(Locale.ROOT));
    }
    return type.cast(value);
  }
}
