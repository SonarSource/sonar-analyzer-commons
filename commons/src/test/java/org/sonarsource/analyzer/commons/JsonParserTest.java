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
import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.assertj.core.api.Assertions.assertThat;

public class JsonParserTest {

  @Test
  public void parse() throws Exception {
    JsonParser parser = new JsonParser();
    Map<String, Object> map = parser.parse("{ \"name\" : \"Paul\" }");
    Object name = map.get("name");
    assertThat(name).isEqualTo("Paul");
  }

  @Test
  @SuppressWarnings("unchecked")
  public void parse_ordered_keeps_the_order_of_the_keys() {
    Map<String, Object> map = new JsonParser().parseOrdered("{ \"z\": {\"b\": 1, \"a\": 2}, \"y\": [3, 1, 2], \"x\": 0 }");
    assertThat(map).containsOnlyKeys("z", "y", "x");
    assertThat(map.keySet()).containsExactly("z", "y", "x");
    assertThat((List<Object>) map.get("y")).containsExactly(3L, 1L, 2L);
    assertThat(new ArrayList<Object>(((Map<?, ?>) map.get("z")).keySet())).containsExactly("b", "a");
  }

  @Test(expected = IllegalArgumentException.class)
  public void invalid_json() {
    new JsonParser().parse("{{}");
  }
}
