/*
 * SonarSource Analyzers Test Commons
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
package org.sonarsource.analyzer.commons.checks.coverage;

import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class UtilityClassTest {

  @Test
  public void self_check() throws Exception {
    UtilityClass.assertGoodPractice(UtilityClass.class);
  }

  @Test
  public void error_if_not_final() {
    class Utils { }

    assertThatThrownBy(() -> UtilityClass.assertGoodPractice(Utils.class))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Utility class Utils should be 'final'");
  }

  @Test
  public void error_if_several_constructors() {
    // Constructors are only inspected via reflection by UtilityClass.assertGoodPractice
    @SuppressWarnings("java:S1144")
    final class Utils {
      private Utils() {
        // no-op: only needed to create a second constructor for this test
      }

      private Utils(int a) {
        if (a < 0) {
          throw new IllegalArgumentException("a must not be negative");
        }
      }
    }

    assertThatThrownBy(() -> UtilityClass.assertGoodPractice(Utils.class))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Utility class Utils should only have one constructor.");
  }

  @Test
  public void error_if_constructor_not_private() {
    final class Utils {
      public Utils() {
        // no-op: only needed to be a public constructor for this test
      }
    }

    assertThatThrownBy(() -> UtilityClass.assertGoodPractice(Utils.class))
      .isInstanceOf(IllegalStateException.class)
      .hasMessage("Utils constructor should be private.");
  }

}
