package com.adsync.device.application;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class DeviceApiTokens {
  private static final int TOKEN_BYTES = 32;
  private static final int ENCODED_LENGTH = 43;
  private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
  private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
  private final SecureRandom random = new SecureRandom();

  String generate() {
    byte[] bytes = new byte[TOKEN_BYTES];
    random.nextBytes(bytes);
    return ENCODER.encodeToString(bytes);
  }

  Optional<byte[]> hash(String token) {
    if (token == null || token.length() != ENCODED_LENGTH) {
      return Optional.empty();
    }
    byte[] bytes;
    try {
      bytes = DECODER.decode(token);
    } catch (IllegalArgumentException ignored) {
      return Optional.empty();
    }
    // Chỉ chấp nhận đúng biểu diễn do hệ thống cấp cho dãy byte của token.
    if (!ENCODER.encodeToString(bytes).equals(token)) {
      return Optional.empty();
    }
    try {
      return Optional.of(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException("SHA-256 is unavailable", error);
    }
  }
}
