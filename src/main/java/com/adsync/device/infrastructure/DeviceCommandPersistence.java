package com.adsync.device.infrastructure;

import com.adsync.device.application.DeviceCommands;
import com.adsync.device.domain.Device.Acknowledgement;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.Command.Reference;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class DeviceCommandPersistence implements DeviceCommands {
  private final JpaDeviceCommands commands;

  @Override
  public void create(Command command) {
    commands.save(new DeviceCommandEntity(command));
  }

  @Override
  public Optional<Command> find(UUID deviceId, UUID commandId) {
    return commands.findByDeviceIdAndId(deviceId, commandId).map(DeviceCommandEntity::toDomain);
  }

  @Override
  public List<Reference> findPublications(UUID scheduleVersionId) {
    return commands.findPublications(scheduleVersionId.toString()).stream()
        .map(row -> new Reference(row.getDeviceId(), row.getCommandId()))
        .toList();
  }

  @Override
  @Transactional
  public Optional<Command> claimNext(Instant now) {
    return commands
        .lockNext(now, DeviceCommandEntity.MAX_ATTEMPTS)
        .map(
            command -> {
              command.claim(now);
              return command.toDomain();
            });
  }

  @Override
  @Transactional
  public void expireOrFail(Instant now) {
    commands.expireOrFail(now, DeviceCommandEntity.MAX_ATTEMPTS);
  }

  @Override
  public void cancelActive(UUID deviceId, Instant now) {
    commands.cancelActive(deviceId, now);
  }

  @Override
  @Transactional
  public void recordSent(Command command, Instant now) {
    commands
        .lockByDeviceIdAndId(command.deviceId(), command.id())
        .ifPresent(entity -> entity.recordSent(command.attemptCount(), now));
  }

  @Override
  @Transactional
  public void recordFailure(Command command, String reason, Instant now) {
    commands
        .lockByDeviceIdAndId(command.deviceId(), command.id())
        .ifPresent(entity -> entity.recordFailure(command.attemptCount(), reason, now));
  }

  @Override
  @Transactional
  public void acknowledge(Acknowledgement acknowledgement, Instant now) {
    commands
        .lockByDeviceIdAndId(acknowledgement.deviceId(), acknowledgement.commandId())
        .ifPresent(entity -> entity.acknowledge(acknowledgement.status(), now));
  }
}
