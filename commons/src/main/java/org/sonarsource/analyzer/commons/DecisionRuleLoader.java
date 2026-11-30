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
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRepository;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRule;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.Policy;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Declares the decision rules whose {@code <rule key>_decision.json} files rule-api copied next to the rule metadata.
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
   * Declares the decision of each rule that has a decision file. A rule without one is skipped. An unreadable or invalid file is logged and
   * skipped, so that the candidates of that rule take the fallback of their kind instead of failing the analysis.
   */
  public void addDecisionRules(DecisionRulesDefinition.Context context, String repositoryKey, Collection<String> ruleKeys) {
    NewDecisionRepository repository = context.createRepository(repositoryKey);
    for (String ruleKey : new LinkedHashSet<>(ruleKeys)) {
      String path = "/" + resourceFolder + "/" + ruleKey + "_decision.json";
      if (DecisionRuleLoader.class.getResource(path) != null) {
        try {
          // Parse the entire file before adding a rule to the repository builder.
          Decision decision = parseDecision(jsonParser.parseOrdered(Resources.toString(path, UTF_8)));
          decision.declare(repository.createRule(ruleKey));
        } catch (IOException | RuntimeException e) {
          LOG.warn("Invalid decision file {}: {}", path, e.getMessage());
        }
      }
    }
    repository.done();
  }

  private static Decision parseDecision(Map<String, Object> decision) {
    int version = get(decision, "version", Number.class).intValue();
    String question = get(decision, "question", String.class);
    String instructions = get(decision, "instructions", String.class);
    Policy policy = Policy.valueOf(get(decision, "policy", String.class).toUpperCase(Locale.ROOT));
    Map<String, String> facts = new LinkedHashMap<>();
    get(decision, "facts", Map.class).forEach((name, fact) -> facts.put((String) name, get((Map<?, ?>) fact, "description", String.class)));
    String[] keyFacts = decision.containsKey("keyFacts")
      ? ((List<?>) get(decision, "keyFacts", List.class)).stream().map(String.class::cast).toArray(String[]::new)
      : null;
    Double threshold = decision.containsKey("confidenceThresholdOverride")
      ? get(decision, "confidenceThresholdOverride", Number.class).doubleValue()
      : null;
    return new Decision(version, question, instructions, policy, facts, keyFacts, threshold);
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
