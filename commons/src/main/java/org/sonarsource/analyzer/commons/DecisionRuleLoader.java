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

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRepository;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRule;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.Policy;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Declares the decision rules whose {@code <rule key>.json} metadata carries a top-level {@code decision} object.
 * <p>
 * Only use it when the runtime API is 14.4 or later: {@link DecisionRulesDefinition} does not exist on older engines.
 */
public class DecisionRuleLoader {

  private static final Logger LOG = LoggerFactory.getLogger(DecisionRuleLoader.class);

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
   * {@link RuleMetadataLoader#addRulesByRuleKey} adds rules to a rules repository. A rule without a metadata file or without a
   * {@code decision} key is skipped. An unreadable or invalid specification is logged and skipped, so that the candidates of that rule
   * take the fallback of their kind instead of failing the analysis. The caller calls {@link NewDecisionRepository#done()} once it has
   * added all its decision rules.
   */
  public void addDecisionRules(NewDecisionRepository repository, Collection<String> ruleKeys) {
    for (String ruleKey : new LinkedHashSet<>(ruleKeys)) {
      read("/" + resourceFolder + "/" + ruleKey + ".json").ifPresent(decision -> decision.declare(repository.createRule(ruleKey)));
    }
  }

  @SuppressWarnings("unchecked")
  private Optional<Decision> read(String path) {
    if (DecisionRuleLoader.class.getResource(path) == null) {
      return Optional.empty();
    }
    try {
      Map<String, Object> metadata = jsonParser.parseOrdered(Resources.toString(path, UTF_8));
      if (!metadata.containsKey("decision")) {
        return Optional.empty();
      }
      Object rawDecision = metadata.get("decision");
      if (!(rawDecision instanceof Map<?, ?>)) {
        throw new IllegalArgumentException("'decision' must be an object");
      }
      return Optional.of(parseDecision((Map<String, Object>) rawDecision));
    } catch (IOException | RuntimeException e) {
      LOG.warn("Invalid decision metadata in {}: {}", path, e.getMessage());
      return Optional.empty();
    }
  }

  /**
   * Checks everything the repository builder checks: a rule created from an invalid file would stay incomplete and make
   * {@link NewDecisionRepository#done()} fail the analysis.
   */
  private static Decision parseDecision(Map<String, Object> decision) {
    int version = get(decision, "version", Number.class).intValue();
    check(version > 0, "'version' must be positive");
    String question = notBlank(get(decision, "question", String.class), "'question'");
    String instructions = notBlank(get(decision, "instructions", String.class), "'instructions'");
    Policy policy = Policy.valueOf(get(decision, "policy", String.class).toUpperCase(Locale.ROOT));
    Map<String, String> facts = new LinkedHashMap<>();
    get(decision, "facts", Map.class).forEach((name, fact) -> facts.put(
      notBlank((String) name, "a fact name"),
      notBlank(get((Map<?, ?>) fact, "description", String.class), "the description of fact '" + name + "'")));
    check(!facts.isEmpty(), "'facts' must not be empty");
    String[] keyFacts = null;
    if (decision.containsKey("keyFacts")) {
      keyFacts = ((List<?>) get(decision, "keyFacts", List.class)).stream().map(String.class::cast).toArray(String[]::new);
      check(keyFacts.length > 0, "'keyFacts' must not be empty");
      check(facts.keySet().containsAll(List.of(keyFacts)), "'keyFacts' must be declared facts");
    }
    Double threshold = null;
    if (decision.containsKey("confidenceThresholdOverride")) {
      threshold = get(decision, "confidenceThresholdOverride", Number.class).doubleValue();
      check(threshold > 0 && threshold <= 1, "'confidenceThresholdOverride' must be in (0, 1]");
    }
    return new Decision(version, question, instructions, policy, facts, keyFacts, threshold);
  }

  private static String notBlank(String value, String name) {
    check(!value.isBlank(), name + " must not be blank");
    return value;
  }

  private static void check(boolean condition, String message) {
    if (!condition) {
      throw new IllegalArgumentException(message);
    }
  }

  private record Decision(int version, String question, String instructions, Policy policy, Map<String, String> facts,
    @Nullable String[] keyFacts, @Nullable Double threshold) {

    void declare(NewDecisionRule rule) {
      rule.setVersion(version).setQuestion(question).setInstructions(instructions).setPolicy(policy);
      facts.forEach(rule::addFact);
      if (keyFacts != null) {
        rule.setKeyFacts(keyFacts);
      }
      if (threshold != null) {
        rule.setConfidenceThresholdOverride(threshold);
      }
    }
  }

  private static <T> T get(Map<?, ?> json, String name, Class<T> type) {
    Object value = json.get(name);
    if (!type.isInstance(value)) {
      throw new IllegalArgumentException("'" + name + "' must be a " + type.getSimpleName().toLowerCase(Locale.ROOT));
    }
    return type.cast(value);
  }
}
