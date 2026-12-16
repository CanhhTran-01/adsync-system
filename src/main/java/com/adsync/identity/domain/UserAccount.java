package com.adsync.identity.domain;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

public record UserAccount(
    UUID id, String email, String passwordHash, String displayName, Role role, boolean enabled) {

  public record DisplayName(UUID id, String displayName) {}

  public enum Role {
    ADMIN,
    USER
  }

  public static String normalizeEmail(String email) {
    return email.strip().toLowerCase(Locale.ROOT);
  }

  public static boolean fitsBcrypt(String password) {
    return password.getBytes(StandardCharsets.UTF_8).length <= 72;
  }
}
