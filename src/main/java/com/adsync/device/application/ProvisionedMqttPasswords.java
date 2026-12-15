package com.adsync.device.application;

import java.util.Optional;
import java.util.UUID;

public interface ProvisionedMqttPasswords {
  Optional<String> findProvisionedPassword(UUID deviceId);
}
