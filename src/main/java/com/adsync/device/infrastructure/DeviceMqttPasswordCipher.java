package com.adsync.device.infrastructure;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class DeviceMqttPasswordCipher {
  private static final int KEY_BYTES = 32;
  private static final int NONCE_BYTES = 12;
  private static final int TAG_BITS = 128;
  private static final String INVALID_KEY =
      "ADSYNC_MQTT_CREDENTIAL_KEY must encode 32 bytes in Base64";
  private static final String INVALID_CIPHERTEXT = "Invalid device MQTT password ciphertext";

  private final SecureRandom random = new SecureRandom();
  private final SecretKey key;

  DeviceMqttPasswordCipher(@Value("${adsync.device.mqtt.credential-key}") String configuredKey) {
    key = configuredKey.isBlank() ? null : readKey(configuredKey);
  }

  byte[] encrypt(UUID deviceId, String password) {
    if (password == null || password.isBlank()) {
      throw new IllegalArgumentException("Device MQTT password is required");
    }

    byte[] nonce = new byte[NONCE_BYTES];
    random.nextBytes(nonce);
    try {
      var cipher = newCipher(Cipher.ENCRYPT_MODE, deviceId, nonce);
      byte[] ciphertext = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
      // Lưu nonce trước bản mã và thẻ xác thực để có thể giải mã sau khi khởi động lại.
      return ByteBuffer.allocate(nonce.length + ciphertext.length)
          .put(nonce)
          .put(ciphertext)
          .array();
    } catch (GeneralSecurityException error) {
      throw new IllegalStateException("Could not encrypt device MQTT password", error);
    }
  }

  String decrypt(UUID deviceId, byte[] encryptedPassword) {
    if (encryptedPassword == null
        || encryptedPassword.length <= NONCE_BYTES + TAG_BITS / Byte.SIZE) {
      throw new IllegalArgumentException(INVALID_CIPHERTEXT);
    }

    byte[] nonce = Arrays.copyOf(encryptedPassword, NONCE_BYTES);
    try {
      var cipher = newCipher(Cipher.DECRYPT_MODE, deviceId, nonce);
      byte[] password =
          cipher.doFinal(encryptedPassword, NONCE_BYTES, encryptedPassword.length - NONCE_BYTES);
      return new String(password, StandardCharsets.UTF_8);
    } catch (AEADBadTagException error) {
      throw new IllegalArgumentException(INVALID_CIPHERTEXT, error);
    } catch (GeneralSecurityException error) {
      throw new IllegalStateException("Could not decrypt device MQTT password", error);
    }
  }

  private Cipher newCipher(int mode, UUID deviceId, byte[] nonce) throws GeneralSecurityException {
    if (key == null) {
      throw new IllegalStateException("ADSYNC_MQTT_CREDENTIAL_KEY is required");
    }
    var cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
    // UUID tham gia xác thực để bản mã của một thiết bị không dùng được cho thiết bị khác.
    cipher.updateAAD(deviceId.toString().getBytes(StandardCharsets.UTF_8));
    return cipher;
  }

  private static SecretKey readKey(String configuredKey) {
    byte[] keyBytes;
    try {
      keyBytes = Base64.getDecoder().decode(configuredKey.strip());
    } catch (IllegalArgumentException ignored) {
      throw new IllegalStateException(INVALID_KEY);
    }
    if (keyBytes.length != KEY_BYTES) {
      throw new IllegalStateException(INVALID_KEY);
    }
    return new SecretKeySpec(keyBytes, "AES");
  }
}
