package com.adsync.device.application;

import com.adsync.device.domain.Device.Acknowledgement;
import com.adsync.device.domain.Device.Command;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface DeviceCommands {
  void create(Command command);

  Optional<Command> find(UUID deviceId, UUID commandId);

  Optional<Command> claimNext(Instant now);

  void expireOrFail(Instant now);

  void recordSent(Command command, Instant now);

  void acknowledge(Acknowledgement acknowledgement, Instant now);
}
