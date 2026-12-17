package com.adsync.device.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaDownloads;
import com.adsync.device.domain.PlaybackEvent;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DevicePlaybackEventIngestion {
  private final PlaybackLogs logs;
  private final PlaybackScheduleEntries schedules;
  private final PlaybackCampaignTargets campaigns;
  private final MediaDownloads media;
  private final Devices devices;

  @Transactional
  public Result ingest(UUID deviceId, List<PlaybackEvent> events) {
    int currentAssignment =
        devices
            .find(deviceId)
            .orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND))
            .assignmentVersion();
    // Các lô chồng nhau ghi theo cùng thứ tự khóa; lần xuất hiện đầu tiên giữ nội dung.
    var unique = new TreeMap<UUID, PlaybackEvent>();
    for (var event : events) {
      if (event.endedAt().isBefore(event.startedAt())
          || event.result().indexOf('\0') >= 0
          || event.assignmentVersion() < 0
          || event.assignmentVersion() > currentAssignment) {
        throw new AppException(ErrorCode.VALIDATION_ERROR);
      }
      unique.putIfAbsent(event.eventId(), event);
    }

    int inserted = 0;
    for (var event : unique.values()) {
      if (logs.insertIfAbsent(deviceId, resolveReferences(deviceId, event))) {
        inserted++;
      }
    }
    return new Result(inserted, events.size() - inserted);
  }

  private PlaybackEvent resolveReferences(UUID deviceId, PlaybackEvent event) {
    // Gắn lịch đúng thiết bị và đúng nội dung.
    if (event.scheduleEntryId() != null) {
      var entry =
          schedules
              .findPublishedEntry(deviceId, event.scheduleEntryId())
              .filter(reference -> reference.matches(event))
              .orElse(null);
      if (entry != null) {
        return event.withReferences(entry.mediaId(), entry.campaignId(), entry.entryId());
      }
    }

    // Vẫn lưu kết quả phát khi tham chiếu cũ đã mất.
    UUID mediaId =
        event.mediaId() != null && media.exists(event.mediaId()) ? event.mediaId() : null;
    UUID campaignId =
        event.campaignId() != null && campaigns.includes(event.campaignId(), deviceId)
            ? event.campaignId()
            : null;
    return event.withReferences(mediaId, campaignId, null);
  }

  public record Result(int inserted, int duplicates) {}
}
