package com.adsync.scheduling.api;

import com.adsync.scheduling.domain.ScheduleVersion.Publication;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

record SchedulePublicationResponse(
    UUID scheduleVersionId, Status status, Instant publishedAt, List<Command> commands) {
  static SchedulePublicationResponse from(Publication publication) {
    var version = publication.version();
    return new SchedulePublicationResponse(
        version.id(),
        version.status(),
        version.publishedAt(),
        publication.commands().stream()
            .map(command -> new Command(command.deviceId(), command.commandId()))
            .toList());
  }

  record Command(UUID deviceId, UUID commandId) {}
}
