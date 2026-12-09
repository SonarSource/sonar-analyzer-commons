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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRepository;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRule;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.Policy;
import org.sonar.api.rule.RuleKey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

public class DecisionRuleLoaderTest {

  private static final String RESOURCE_FOLDER = "org/sonarsource/analyzer/commons/decisions";

  private final RecordingRepository repository = new RecordingRepository("repo");
  private final DecisionRuleLoader loader = new DecisionRuleLoader(RESOURCE_FOLDER);

  @Test
  public void declares_every_field_and_keeps_the_order_of_the_facts() {
    loader.addDecisionRules(repository, List.of("S1"));

    assertThat(repository.rules).hasSize(1);
    RecordedRule rule = repository.rules.get("S1");
    assertThat(rule.ruleKey).isEqualTo(RuleKey.of("repo", "S1"));
    assertThat(rule.version).isEqualTo(2);
    assertThat(rule.question).isEqualTo("Is this finding a true positive?");
    assertThat(rule.instructions).isEqualTo("Answer from the facts only.");
    assertThat(rule.facts).containsExactly(
      entry("testName", "The name of the unit test"),
      entry("testBody", "The body of the unit test"),
      entry("imports", "List of imports in the file"));
    assertThat(rule.keyFacts).containsExactly("testName", "testBody");
    assertThat(rule.policy).isEqualTo(Policy.PREFER_FALSE_NEGATIVE);
    assertThat(rule.confidenceThreshold).isEqualTo(0.9);
  }

  @Test
  public void leaves_optional_fields_unset() {
    loader.addDecisionRules(repository, List.of("S2"));

    assertThat(repository.rules).hasSize(1);
    RecordedRule rule = repository.rules.get("S2");
    assertThat(rule.policy).isEqualTo(Policy.PREFER_FALSE_POSITIVE);
    assertThat(rule.keyFacts).isNull();
    assertThat(rule.confidenceThreshold).isNull();
  }

  @Test
  public void skips_rules_without_a_decision_and_declares_each_rule_once() {
    loader.addDecisionRules(repository, List.of("S12", "S2", "S2"));

    assertThat(repository.rules).containsOnlyKeys("S2");
  }

  @Test
  public void adds_to_the_repository_of_the_caller_without_completing_it() {
    repository.createRule("S1");

    loader.addDecisionRules(repository, List.of("S2"));

    assertThat(repository.rules).containsOnlyKeys("S1", "S2");
    assertThat(repository.done).isFalse();
  }

  @Test
  public void does_not_hide_a_rule_already_declared_in_the_repository() {
    List<String> ruleKeys = List.of("S2");
    loader.addDecisionRules(repository, ruleKeys);

    assertThatThrownBy(() -> loader.addDecisionRules(repository, ruleKeys))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage("Duplicate rule S2");
  }

  @Test
  public void fails_on_missing_or_unreadable_metadata_file() {
    assertFailure("S6", "Can't read resource: " + RESOURCE_FOLDER + "/S6.json");
    assertFailure("S4", "Can't read resource: " + RESOURCE_FOLDER + "/S4.json");
  }

  @Test
  public void fails_on_invalid_decision_metadata() {
    assertInvalid("S13", "'decision' must be an object");
    assertInvalid("decision-null", "'decision' must be an object");
    assertInvalid("S5", "'version' must be a number");
    assertInvalid("S7", "'version' must be positive");
    assertInvalid("version-fraction", "'version' must be an integer");
    assertInvalid("version-overflow", "'version' must be an integer");
    assertInvalid("question-blank", "'question' must not be blank");
    assertInvalid("S11", "'instructions' must not be blank");
    assertInvalid("S3", "'policy' must be one of [PREFER_FALSE_POSITIVE, PREFER_FALSE_NEGATIVE]");
    assertInvalid("policy-missing", "'policy' must be a string");
    assertInvalid("facts-not-object", "'facts' must be a map");
    assertInvalid("S8", "'facts' must not be empty");
    assertInvalid("fact-not-object", "fact 'a' must be an object");
    assertInvalid("fact-name-blank", "a fact name must not be blank");
    assertInvalid("fact-description-missing", "'description' must be a string");
    assertInvalid("fact-description-blank", "the description of fact 'a' must not be blank");
    assertInvalid("key-facts-not-list", "'keyFacts' must be a list");
    assertInvalid("key-facts-not-strings", "'keyFacts' entries must be strings");
    assertInvalid("key-facts-empty", "'keyFacts' must not be empty");
    assertInvalid("key-facts-duplicate", "'keyFacts' must not contain duplicates");
    assertInvalid("S9", "'keyFacts' must be declared facts");
    assertInvalid("threshold-not-number", "'confidenceThresholdOverride' must be a number");
    assertInvalid("threshold-zero", "'confidenceThresholdOverride' must be in (0, 1]");
    assertInvalid("S10", "'confidenceThresholdOverride' must be in (0, 1]");

    assertThat(repository.rules).isEmpty();
  }

  private void assertInvalid(String ruleKey, String message) {
    assertFailure(ruleKey, "Invalid decision metadata for rule " + ruleKey + ": " + message);
  }

  private void assertFailure(String ruleKey, String message) {
    List<String> ruleKeys = List.of(ruleKey);
    assertThatThrownBy(() -> loader.addDecisionRules(repository, ruleKeys))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage(message);
  }

  private static class RecordingRepository implements NewDecisionRepository {
    private final String key;
    private final Map<String, RecordedRule> rules = new LinkedHashMap<>();
    private boolean done;

    private RecordingRepository(String key) {
      this.key = key;
    }

    @Override
    public NewDecisionRule createRule(String ruleKey) {
      RecordedRule rule = new RecordedRule(RuleKey.of(key, ruleKey));
      if (rules.putIfAbsent(ruleKey, rule) != null) {
        throw new IllegalArgumentException("Duplicate rule " + ruleKey);
      }
      return rule;
    }

    @Override
    public void done() {
      done = true;
    }
  }

  private static class RecordedRule implements NewDecisionRule {
    private final RuleKey ruleKey;
    private final Map<String, String> facts = new LinkedHashMap<>();
    private int version;
    private String question;
    private String instructions;
    private List<String> keyFacts;
    private Policy policy;
    private Double confidenceThreshold;

    private RecordedRule(RuleKey ruleKey) {
      this.ruleKey = ruleKey;
    }

    @Override
    public NewDecisionRule setVersion(int version) {
      this.version = version;
      return this;
    }

    @Override
    public NewDecisionRule setQuestion(String question) {
      this.question = question;
      return this;
    }

    @Override
    public NewDecisionRule setInstructions(String instructions) {
      this.instructions = instructions;
      return this;
    }

    @Override
    public NewDecisionRule addFact(String name, String description) {
      facts.put(name, description);
      return this;
    }

    @Override
    public NewDecisionRule setKeyFacts(String... names) {
      this.keyFacts = List.of(names);
      return this;
    }

    @Override
    public NewDecisionRule setPolicy(Policy policy) {
      this.policy = policy;
      return this;
    }

    @Override
    public NewDecisionRule setConfidenceThresholdOverride(double threshold) {
      this.confidenceThreshold = threshold;
      return this;
    }
  }
}
