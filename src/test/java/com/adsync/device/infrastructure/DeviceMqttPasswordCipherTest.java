package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DeviceMqttPasswordCipherTest {
  private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
  private static final String PASSWORD = " mü-设备-password ";
  private final UUID deviceId = UUID.randomUUID();
  private final DeviceMqttPasswordCipher cipher = new DeviceMqttPasswordCipher(KEY);

  @Test
  void decryptsAfterRecreatingTheCipherWithTheSameKey() {
    byte[] encrypted = cipher.encrypt(deviceId, PASSWORD);

    assertThat(new DeviceMqttPasswordCipher(KEY).decrypt(deviceId, encrypted)).isEqualTo(PASSWORD);
  }

  @Test
  void usesAFreshNonceForEachEncryption() {
    byte[] first = cipher.encrypt(deviceId, PASSWORD);
    byte[] second = cipher.encrypt(deviceId, PASSWORD);

    assertThat(Arrays.copyOf(first, 12)).isNotEqualTo(Arrays.copyOf(second, 12));
    assertThat(cipher.decrypt(deviceId, second)).isEqualTo(PASSWORD);
  }

  @Test
  void rejectsCiphertextBelongingToAnotherDevice() {
    byte[] encrypted = cipher.encrypt(deviceId, PASSWORD);

    assertThatThrownBy(() -> cipher.decrypt(UUID.randomUUID(), encrypted))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Invalid device MQTT password ciphertext");
  }

  @Test
  void rejectsTamperedCiphertext() {
    byte[] encrypted = cipher.encrypt(deviceId, PASSWORD);
    encrypted[encrypted.length - 1] ^= 1;

    assertThatThrownBy(() -> cipher.decrypt(deviceId, encrypted))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Invalid device MQTT password ciphertext");
  }

  @Test
  void rejectsCiphertextEncryptedWithAnotherKey() {
    byte[] encrypted = cipher.encrypt(deviceId, PASSWORD);
    byte[] otherKey = new byte[32];
    otherKey[0] = 1;
    var otherCipher = new DeviceMqttPasswordCipher(Base64.getEncoder().encodeToString(otherKey));

    assertThatThrownBy(() -> otherCipher.decrypt(deviceId, encrypted))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Invalid device MQTT password ciphertext");
  }

  @Test
  void rejectsTruncatedCiphertext() {
    assertThatThrownBy(() -> cipher.decrypt(deviceId, new byte[12]))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Invalid device MQTT password ciphertext");
  }

  @Test
  void requiresTheConfiguredKeyWhenEncryptingOrDecrypting() {
    var unconfigured = new DeviceMqttPasswordCipher("");
    byte[] encrypted = cipher.encrypt(deviceId, PASSWORD);

    assertThatThrownBy(() -> unconfigured.encrypt(deviceId, PASSWORD))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ADSYNC_MQTT_CREDENTIAL_KEY is required");
    assertThatThrownBy(() -> unconfigured.decrypt(deviceId, encrypted))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ADSYNC_MQTT_CREDENTIAL_KEY is required");
  }

  @ParameterizedTest
  @ValueSource(strings = {"invalid!", "AAAAAAAAAAAAAAAAAAAAAA=="})
  void rejectsInvalidKeysAtConstruction(String configuredKey) {
    assertThatThrownBy(() -> new DeviceMqttPasswordCipher(configuredKey))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("ADSYNC_MQTT_CREDENTIAL_KEY must encode 32 bytes in Base64");
  }
}
