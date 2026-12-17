package com.adsync.scheduling.application;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toSet;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceSchedulePublisher;
import com.adsync.device.domain.Device.PublishSchedule;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.domain.ScheduleVersion.Entry;
import com.adsync.scheduling.domain.ScheduleVersion.Publication;
import com.adsync.scheduling.domain.ScheduleVersion.Publication.Delivery;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SchedulePublicationService {
  private final ScheduleLifecycle lifecycle;
  private final ScheduleQueries schedules;
  private final ScheduleInputService inputs;
  private final DeviceSchedulePublisher devices;

  @Transactional
  public Publication publish(CurrentUser user, UUID versionId, Boolean confirmed) {
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
    if (!Boolean.TRUE.equals(confirmed)) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }

    // Khóa phiên bản để các yêu cầu gửi lại dùng chung tập lệnh đã tạo.
    var version =
        lifecycle
            .findOwnedForUpdate(versionId, user.id())
            .orElseThrow(() -> new AppException(ErrorCode.SCHEDULE_NOT_FOUND));
    if (version.status() == Status.PUBLISHED) {
      var deliveries =
          devices.findPublications(versionId).stream()
              .map(command -> new Delivery(command.deviceId(), command.commandId()))
              .toList();
      return new Publication(version, deliveries);
    }
    if (version.status() != Status.APPROVED) {
      throw new AppException(ErrorCode.SCHEDULE_NOT_APPROVED);
    }

    var entries =
        schedules
            .findOwnedDetail(versionId, user.id())
            .orElseThrow(() -> new AppException(ErrorCode.SCHEDULE_NOT_FOUND))
            .entries();
    if (entries.isEmpty()) {
      throw new AppException(ErrorCode.SCHEDULE_EMPTY);
    }
    // Kiểm tra các mục tiêu sau khi giữ khóa để bỏ gán không xen vào lúc phát hành.
    devices.lockTargets(user, entries.stream().map(Entry::deviceId).toList());
    validateEntries(user, entries);

    // Lưu trạng thái và lệnh trong cùng giao dịch trước khi Device gửi qua MQTT.
    var deliveries = enqueueByDevice(user, versionId, entries);
    var published = version.published(Instant.now().truncatedTo(ChronoUnit.MICROS));
    lifecycle.save(published);
    return new Publication(published, deliveries);
  }

  private void validateEntries(CurrentUser user, List<Entry> entries) {
    // Đối chiếu với campaign và playlist hiện tại vì chúng có thể thay đổi sau lúc xếp lịch.
    entries.stream()
        .collect(groupingBy(Entry::campaignId))
        .forEach(
            (campaignId, slots) -> {
              var input = inputs.load(user, campaignId);
              var campaign = input.campaign().details();
              var targets = Set.copyOf(input.deviceIds());
              var readyMedia =
                  input.items().stream().map(item -> item.item().mediaId()).collect(toSet());
              for (var slot : slots) {
                if (!targets.contains(slot.deviceId())
                    || !campaign.playlistId().equals(slot.playlistId())
                    || !readyMedia.contains(slot.mediaId())
                    || slot.startAt().isBefore(campaign.startAt())
                    || slot.endAt().isAfter(campaign.endAt())) {
                  throw new AppException(ErrorCode.SCHEDULE_INPUT_CHANGED);
                }
              }
            });
  }

  private List<Delivery> enqueueByDevice(CurrentUser user, UUID versionId, List<Entry> entries) {
    var byDevice =
        entries.stream().collect(groupingBy(Entry::deviceId, LinkedHashMap::new, toList()));
    return byDevice.entrySet().stream()
        .map(
            target -> {
              var slots =
                  target.getValue().stream()
                      .map(
                          slot ->
                              new PublishSchedule.Entry(
                                  slot.id(),
                                  slot.mediaId(),
                                  slot.campaignId(),
                                  slot.startAt(),
                                  slot.endAt()))
                      .toList();
              var command =
                  devices.enqueue(user, target.getKey(), new PublishSchedule(versionId, slots));
              return new Delivery(command.deviceId(), command.id());
            })
        .toList();
  }
}
