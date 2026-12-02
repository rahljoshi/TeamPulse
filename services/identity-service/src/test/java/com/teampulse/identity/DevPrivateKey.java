package com.teampulse.identity;

import java.nio.file.Files;
import java.nio.file.Path;

final class DevPrivateKey {

  private DevPrivateKey() {}

  static Path path() {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null) {
      Path candidate = dir.resolve("dev-keys").resolve("identity-jwt-private.pem");
      if (Files.isRegularFile(candidate)) {
        return candidate;
      }
      dir = dir.getParent();
    }
    throw new IllegalStateException("dev-keys/identity-jwt-private.pem not found");
  }

  static String pem() {
    try {
      return Files.readString(path());
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }
}
