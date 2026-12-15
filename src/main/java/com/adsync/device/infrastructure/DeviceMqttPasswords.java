package com.adsync.device.infrastructure;

import com.adsync.device.application.ProvisionedMqttPasswords;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
class DeviceMqttPasswords implements ProvisionedMqttPasswords {
  private static final int PASSWORD_BYTES = 32;

  private final JpaDevices devices;
  private final DeviceMqttPasswordCipher cipher;
  private final SecureRandom random = new SecureRandom();

  // Hoàn tất giao dịch lưu bản mã trước khi bên gọi gửi mật khẩu tới Mosquitto.
  @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
  public Optional<String> getOrCreatePendingPassword(UUID deviceId) {
    var saved = devices.findPendingMqttPasswordCiphertext(deviceId);
    if (saved.isPresent()) {
      return Optional.of(cipher.decrypt(deviceId, saved.get()));
    }

    byte[] randomBytes = new byte[PASSWORD_BYTES];
    random.nextBytes(randomBytes);
    String password = Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    byte[] ciphertext = cipher.encrypt(deviceId, password);
    if (devices.savePendingMqttPasswordIfMissing(deviceId, ciphertext, Instant.now()) == 1) {
      return Optional.of(password);
    }

    // Nếu giao dịch khác đã ghi trước, đọc lại bản mã đã được lưu.
    return devices
        .findPendingMqttPasswordCiphertext(deviceId)
        .map(value -> cipher.decrypt(deviceId, value));
  }

  @Override
  public Optional<String> findProvisionedPassword(UUID deviceId) {
    return devices
        .findProvisionedMqttPasswordCiphertext(deviceId)
        .map(ciphertext -> cipher.decrypt(deviceId, ciphertext));
  }
}
