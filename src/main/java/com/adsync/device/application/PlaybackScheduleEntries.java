package com.adsync.device.application;

import com.adsync.device.domain.PlaybackEvent.ScheduleReference;
import java.util.Optional;
import java.util.UUID;

public interface PlaybackScheduleEntries {
  Optional<ScheduleReference> findPublishedEntry(UUID deviceId, UUID entryId);
}
