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

import java.util.List;
import java.util.Map;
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
   * skipped. The values of the {@code decision} object are set on the rule as they are: {@link NewDecisionRule} and
   * {@link NewDecisionRepository#done()} validate them. The caller calls {@link NewDecisionRepository#done()} once it has added all its
   * decision rules.
   */
  public void addDecisionRulesByRuleKey(NewDecisionRepository repository, List<String> ruleKeys) {
    for (String ruleKey : ruleKeys) {
      addDecisionRuleByRuleKey(repository, ruleKey);
    }
  }

  private void addDecisionRuleByRuleKey(NewDecisionRepository repository, String ruleKey) {
    Map<String, Object> metadata = RuleMetadataLoader.readMetadata(resourceFolder, ruleKey, jsonParser::parseOrdered);
    if (metadata.get("decision") != null) {
      setDecisionFromJson(repository.createRule(ruleKey), RuleMetadataLoader.getMap(metadata, "decision"));
    }
  }

  private static void setDecisionFromJson(NewDecisionRule rule, Map<String, Object> decision) {
    rule.setVersion(RuleMetadataLoader.getInt(decision, "version"));
    rule.setQuestion(RuleMetadataLoader.getString(decision, "question"));
    rule.setInstructions(RuleMetadataLoader.getString(decision, "instructions"));
    Map<String, Object> facts = RuleMetadataLoader.getMap(decision, "facts");
    facts.keySet().forEach(name -> rule.addFact(name, RuleMetadataLoader.getString(RuleMetadataLoader.getMap(facts, name), "description")));
    rule.setPolicy(getPolicy(decision));
    if (decision.get("keyFacts") != null) {
      rule.setKeyFacts(RuleMetadataLoader.getStringArray(decision, "keyFacts"));
    }
    if (decision.get("confidenceThresholdOverride") != null) {
      rule.setConfidenceThresholdOverride(RuleMetadataLoader.getDouble(decision, "confidenceThresholdOverride"));
    }
  }

  private static Policy getPolicy(Map<String, Object> decision) {
    try {
      return Policy.valueOf(RuleMetadataLoader.getUpperCaseString(decision, "policy"));
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("Invalid property: policy", e);
    }
  }
}
