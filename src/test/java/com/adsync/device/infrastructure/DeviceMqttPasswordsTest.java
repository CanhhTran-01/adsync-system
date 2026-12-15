package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DeviceMqttPasswordsTest {
  private final JpaDevices devices = mock(JpaDevices.class);
  private final DeviceMqttPasswordCipher cipher =
      new DeviceMqttPasswordCipher(Base64.getEncoder().encodeToString(new byte[32]));
  private final DeviceMqttPasswords passwords = new DeviceMqttPasswords(devices, cipher);
  private final UUID deviceId = UUID.randomUUID();

  @Test
  void returnsTheSavedPasswordWithoutWriting() {
    when(devices.findPendingMqttPasswordCiphertext(deviceId))
        .thenReturn(Optional.of(cipher.encrypt(deviceId, "saved-device-password")));

    assertThat(passwords.getOrCreatePendingPassword(deviceId)).contains("saved-device-password");
    verify(devices, never())
        .savePendingMqttPasswordIfMissing(eq(deviceId), any(byte[].class), any(Instant.class));
  }

  @Test
  void savesTheEncryptedPasswordBeforeReturningIt() {
    when(devices.findPendingMqttPasswordCiphertext(deviceId)).thenReturn(Optional.empty());
    when(devices.savePendingMqttPasswordIfMissing(
            eq(deviceId), any(byte[].class), any(Instant.class)))
        .thenReturn(1);

    String password = passwords.getOrCreatePendingPassword(deviceId).orElseThrow();
    var saved = ArgumentCaptor.forClass(byte[].class);
    verify(devices).savePendingMqttPasswordIfMissing(eq(deviceId), saved.capture(), any());
    assertThat(password).matches("[A-Za-z0-9_-]{43}");
    assertThat(cipher.decrypt(deviceId, saved.getValue())).isEqualTo(password);
  }

  @Test
  void rereadsTheSavedPasswordWhenAnotherWriterWins() {
    when(devices.findPendingMqttPasswordCiphertext(deviceId))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of(cipher.encrypt(deviceId, "other-writer-password")));
    when(devices.savePendingMqttPasswordIfMissing(
            eq(deviceId), any(byte[].class), any(Instant.class)))
        .thenReturn(0);

    assertThat(passwords.getOrCreatePendingPassword(deviceId)).contains("other-writer-password");
    verify(devices, times(2)).findPendingMqttPasswordCiphertext(deviceId);
  }

  @Test
  void returnsEmptyWhenTheDeviceIsNoLongerEligible() {
    when(devices.findPendingMqttPasswordCiphertext(deviceId)).thenReturn(Optional.empty());
    when(devices.savePendingMqttPasswordIfMissing(
            eq(deviceId), any(byte[].class), any(Instant.class)))
        .thenReturn(0);

    assertThat(passwords.getOrCreatePendingPassword(deviceId)).isEmpty();
    verify(devices, times(2)).findPendingMqttPasswordCiphertext(deviceId);
  }

  @Test
  void decryptsTheProvisionedPasswordForTheRequestedDevice() {
    byte[] ciphertext = cipher.encrypt(deviceId, "provisioned-device-password");
    when(devices.findProvisionedMqttPasswordCiphertext(deviceId))
        .thenReturn(Optional.of(ciphertext));

    assertThat(passwords.findProvisionedPassword(deviceId)).contains("provisioned-device-password");
  }

  @Test
  void returnsEmptyWhenNoProvisionedPasswordIsAvailable() {
    when(devices.findProvisionedMqttPasswordCiphertext(deviceId)).thenReturn(Optional.empty());

    assertThat(passwords.findProvisionedPassword(deviceId)).isEmpty();

    verify(devices).findProvisionedMqttPasswordCiphertext(deviceId);
    verifyNoMoreInteractions(devices);
  }

  @Test
  void rejectsAProvisionedCiphertextForAnotherDevice() {
    byte[] ciphertext = cipher.encrypt(UUID.randomUUID(), "other-device-password");
    when(devices.findProvisionedMqttPasswordCiphertext(deviceId))
        .thenReturn(Optional.of(ciphertext));

    assertThatThrownBy(() -> passwords.findProvisionedPassword(deviceId))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Invalid device MQTT password ciphertext");
  }
}
