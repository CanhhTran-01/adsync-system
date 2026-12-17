package com.adsync.device.application;

import com.adsync.content.application.MediaDownloads;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.Command.Reference;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.PublishSchedule;
import com.adsync.device.domain.Device.PublishSchedule.Entry;
import com.adsync.identity.application.CurrentUser;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DeviceSchedulePublisher {
  private final DeviceService devices;
  private final DeviceCommands commands;
  private final MediaDownloads media;

  @Transactional
  public void lockTargets(CurrentUser user, List<UUID> deviceIds) {
    deviceIds.stream()
        .distinct()
        .sorted()
        .forEach(id -> devices.requireAssignmentForUpdate(user, id));
  }

  @Transactional
  public Command enqueue(CurrentUser user, UUID deviceId, PublishSchedule schedule) {
    // Scheduling chọn phiên bản được phép phát hành. Device kiểm tra quyền với màn hình đích.
    Device device = devices.requireAssignmentForUpdate(user, deviceId);
    schedule.entries().stream().map(Entry::mediaId).distinct().forEach(media::requireReady);

    var now = Instant.now();
    var command =
        new Command(
            UUID.randomUUID(),
            deviceId,
            schedule,
            CommandStatus.PENDING,
            0,
            now.plusSeconds(120),
            null,
            null,
            now,
            null,
            device.assignmentVersion());
    commands.create(command);
    return command;
  }

  @Transactional(readOnly = true)
  public List<Reference> findPublications(UUID scheduleVersionId) {
    return commands.findPublications(scheduleVersionId);
  }
}
