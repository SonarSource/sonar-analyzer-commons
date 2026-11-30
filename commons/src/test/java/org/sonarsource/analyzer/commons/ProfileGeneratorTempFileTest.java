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

import java.io.File;
import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.WatchService;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.UserPrincipalLookupService;
import java.nio.file.spi.FileSystemProvider;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.Assume;
import org.junit.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class ProfileGeneratorTempFileTest {

  @Test
  public void posix_temp_file_is_owner_only() throws Exception {
    Assume.assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));

    ProfileGenerator.RulesConfiguration rulesConfiguration = new ProfileGenerator.RulesConfiguration()
      .add("S1", "p", "v");
    File file = ProfileGenerator.generateProfile("js", "repo", rulesConfiguration, Set.of("S1"));

    assertThat(Files.getPosixFilePermissions(file.toPath())).isEqualTo(PosixFilePermissions.fromString("rw-------"));
    assertThat(file.getName()).startsWith("profile").endsWith(".xml");

    String content = Files.readAllLines(file.toPath()).stream().collect(Collectors.joining());
    assertThat(content)
      .contains("<profile><name>rules</name><language>js</language>")
      .contains("<key>S1</key>");
  }

  @Test
  public void non_posix_fallback_restricts_permissions() throws Exception {
    FileSystem real = FileSystems.getDefault();
    // The fallback is exercised through a fake non-POSIX file system, but the real permissions are checked on a POSIX host.
    Assume.assumeTrue(real.supportedFileAttributeViews().contains("posix"));
    Path target = Files.createTempFile("profile-test", ".xml");
    Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rwxrwxrwx"));
    File targetFile = target.toFile();
    // Path.toFile() refuses paths whose file system differs from FileSystems.getDefault(),
    // which is replaced below, so the created temp path is stubbed to return the real File.
    Path stubbedPath = Mockito.mock(Path.class);
    Mockito.when(stubbedPath.toFile()).thenReturn(targetFile);
    try {
      File result;
      try (MockedStatic<FileSystems> fsMock = Mockito.mockStatic(FileSystems.class, Mockito.CALLS_REAL_METHODS);
           MockedStatic<Files> filesMock = Mockito.mockStatic(Files.class, Mockito.CALLS_REAL_METHODS)) {
        fsMock.when(FileSystems::getDefault).thenReturn(new NonPosixFileSystem(real));
        filesMock.when(() -> Files.createTempFile(ArgumentMatchers.eq("profile"), ArgumentMatchers.eq(".xml"))).thenReturn(stubbedPath);

        ProfileGenerator.RulesConfiguration rulesConfiguration = new ProfileGenerator.RulesConfiguration()
          .add("S1", "p", "v");
        result = ProfileGenerator.generateProfile("js", "repo", rulesConfiguration, Set.of("S1"));
      }

      assertThat(result)
        .isEqualTo(targetFile)
        .canRead()
        .canWrite();
      assertThat(Files.getPosixFilePermissions(target)).isEqualTo(PosixFilePermissions.fromString("rw-------"));

      String content = Files.readAllLines(result.toPath()).stream().collect(Collectors.joining());
      assertThat(content).contains("<key>S1</key>");
    } finally {
      Files.deleteIfExists(target);
    }
  }

  @Test
  public void non_posix_fallback_fails_when_permissions_cannot_be_set() {
    FileSystem real = FileSystems.getDefault();
    Path missing = real.getPath(System.getProperty("java.io.tmpdir"), "profile-missing-" + System.nanoTime() + ".xml");
    assertThat(missing).doesNotExist();
    File missingFile = missing.toFile();
    Path stubbedPath = Mockito.mock(Path.class);
    Mockito.when(stubbedPath.toFile()).thenReturn(missingFile);

    try (MockedStatic<FileSystems> fsMock = Mockito.mockStatic(FileSystems.class, Mockito.CALLS_REAL_METHODS);
         MockedStatic<Files> filesMock = Mockito.mockStatic(Files.class, Mockito.CALLS_REAL_METHODS)) {
      fsMock.when(FileSystems::getDefault).thenReturn(new NonPosixFileSystem(real));
      filesMock.when(() -> Files.createTempFile(ArgumentMatchers.eq("profile"), ArgumentMatchers.eq(".xml"))).thenReturn(stubbedPath);

      ProfileGenerator.RulesConfiguration rulesConfiguration = new ProfileGenerator.RulesConfiguration()
        .add("S1", "p", "v");
      Set<String> ruleKeys = Set.of("S1");

      assertThatThrownBy(() -> ProfileGenerator.generateProfile("js", "repo", rulesConfiguration, ruleKeys))
        .isInstanceOf(IOException.class)
        .hasMessageContaining("Unable to restrict permissions on temporary file");
    }

    assertThat(missing).doesNotExist();
  }

  private static final class NonPosixFileSystem extends FileSystem {
    private final FileSystem delegate;

    NonPosixFileSystem(FileSystem delegate) {
      this.delegate = delegate;
    }

    @Override
    public FileSystemProvider provider() {
      return delegate.provider();
    }

    @Override
    public void close() {
      // no-op: the real default filesystem must not be closed
    }

    @Override
    public boolean isOpen() {
      return delegate.isOpen();
    }

    @Override
    public boolean isReadOnly() {
      return delegate.isReadOnly();
    }

    @Override
    public String getSeparator() {
      return delegate.getSeparator();
    }

    @Override
    public Iterable<Path> getRootDirectories() {
      return delegate.getRootDirectories();
    }

    @Override
    public Iterable<FileStore> getFileStores() {
      return delegate.getFileStores();
    }

    @Override
    public Set<String> supportedFileAttributeViews() {
      return Set.of("basic");
    }

    @Override
    public Path getPath(String first, String... more) {
      return delegate.getPath(first, more);
    }

    @Override
    public PathMatcher getPathMatcher(String syntaxAndPattern) {
      return delegate.getPathMatcher(syntaxAndPattern);
    }

    @Override
    public UserPrincipalLookupService getUserPrincipalLookupService() {
      return delegate.getUserPrincipalLookupService();
    }

    @Override
    public WatchService newWatchService() throws IOException {
      return delegate.newWatchService();
    }
  }
}
