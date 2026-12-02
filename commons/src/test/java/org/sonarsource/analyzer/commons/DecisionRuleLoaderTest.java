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
import org.junit.Rule;
import org.junit.Test;
import org.slf4j.event.Level;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRepository;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.NewDecisionRule;
import org.sonar.api.batch.rule.decision.DecisionRulesDefinition.Policy;
import org.sonar.api.rule.RuleKey;
import org.sonar.api.testfixtures.log.LogTester;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

public class DecisionRuleLoaderTest {

  private static final String RESOURCE_FOLDER = "org/sonarsource/analyzer/commons/decisions";

  @Rule
  public LogTester logTester = new LogTester().setLevel(Level.WARN);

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
    assertThat(logTester.logs()).isEmpty();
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
    loader.addDecisionRules(repository, List.of("S6", "S12", "S2", "S2"));

    assertThat(repository.rules).containsOnlyKeys("S2");
    assertThat(logTester.logs()).isEmpty();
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
    loader.addDecisionRules(repository, List.of("S2"));

    assertThatThrownBy(() -> loader.addDecisionRules(repository, List.of("S2")))
      .isInstanceOf(IllegalArgumentException.class)
      .hasMessage("Duplicate rule S2");
  }

  @Test
  public void logs_and_skips_unreadable_decision_metadata() {
    loader.addDecisionRules(repository, List.of("S3", "S4", "S5", "S13", "S2"));

    assertThat(repository.rules).containsOnlyKeys("S2");
    assertThat(logTester.logs(Level.WARN)).containsExactly(
      "Invalid decision metadata in /" + RESOURCE_FOLDER + "/S3.json: No enum constant "
        + "org.sonar.api.batch.rule.decision.DecisionRulesDefinition.Policy.PREFER_NOTHING",
      "Invalid decision metadata in /" + RESOURCE_FOLDER + "/S4.json: Could not parse JSON",
      "Invalid decision metadata in /" + RESOURCE_FOLDER + "/S5.json: 'version' must be a number",
      "Invalid decision metadata in /" + RESOURCE_FOLDER + "/S13.json: 'decision' must be an object");
  }

  @Test
  public void logs_and_skips_decision_metadata_that_the_repository_would_reject_without_creating_their_rule() {
    loader.addDecisionRules(repository, List.of("S7", "S8", "S9", "S10", "S11", "S2"));

    assertThat(repository.rules).containsOnlyKeys("S2");
    assertThat(logTester.logs(Level.WARN)).containsExactly(
      "Invalid decision metadata in /" + RESOURCE_FOLDER + "/S7.json: 'version' must be positive",
      "Invalid decision metadata in /" + RESOURCE_FOLDER + "/S8.json: 'facts' must not be empty",
      "Invalid decision metadata in /" + RESOURCE_FOLDER + "/S9.json: 'keyFacts' must be declared facts",
      "Invalid decision metadata in /" + RESOURCE_FOLDER + "/S10.json: 'confidenceThresholdOverride' must be in (0, 1]",
      "Invalid decision metadata in /" + RESOURCE_FOLDER + "/S11.json: 'instructions' must not be blank");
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
