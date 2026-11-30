/*
 * SonarSource Performance Measure Library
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
package org.sonarsource.performance.measure.log;

import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JavaLoggerBridgeTest {

  @Test
  void log() {
    java.util.logging.Logger javaLogger = java.util.logging.Logger.getLogger(JavaLoggerBridgeTest.class.getName());
    TestHandler handler = new TestHandler();
    javaLogger.addHandler(handler);

    Logger.overrideFactory(Logger.DEFAULT_FACTORY, "org.sonar.api.UnknownClassName");
    Logger logger = Logger.get(JavaLoggerBridgeTest.class);
    assertThat(logger).isInstanceOf(JavaLoggerBridge.class);
    assertThat(handler.logs).isEmpty();

    javaLogger.setLevel(Level.INFO);
    logger.debug(() -> "A debug message");
    assertThat(handler.logs).isEmpty();

    javaLogger.setLevel(Level.FINER);
    logger.debug(() -> "A debug message");
    logger.info(() -> "An info message");
    logger.warning(() -> "A warning message");
    logger.error(() -> "An error message");
    assertThat(handler.logs).hasToString("""
      [FINE] A debug message
      [INFO] An info message
      [WARNING] A warning message
      [SEVERE] An error message
      """);
  }

  static class TestHandler extends Handler {

    StringBuilder logs = new StringBuilder();

    @Override
    public void publish(LogRecord logRecord) {
      logs.append("[").append(logRecord.getLevel().getName()).append("] ").append(logRecord.getMessage()).append("\n");
    }

    @Override
    public void flush() {
      // no buffering is performed, so there is nothing to flush
    }

    @Override
    public void close() throws SecurityException {
      // no resources are held by this handler, so there is nothing to release
    }

  }
}
