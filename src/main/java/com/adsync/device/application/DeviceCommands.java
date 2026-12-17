package com.adsync.device.application;

import com.adsync.device.domain.Device.Acknowledgement;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.Command.Reference;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceCommands {
  void create(Command command);

  Optional<Command> find(UUID deviceId, UUID commandId);

  List<Reference> findPublications(UUID scheduleVersionId);

  Optional<Command> claimNext(Instant now);

  void expireOrFail(Instant now);

  void cancelActive(UUID deviceId, Instant now);

  void recordSent(Command command, Instant now);

  void recordFailure(Command command, String reason, Instant now);

  void acknowledge(Acknowledgement acknowledgement, Instant now);
}
