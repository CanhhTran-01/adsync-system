package com.adsync.scheduling.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.content.domain.Playlist.PlaybackItem;
import com.adsync.identity.application.CurrentUser;
import com.adsync.scheduling.application.ScheduleInputService.Input;
import com.adsync.scheduling.domain.SchedulePlan;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ScheduleOptimizationService {
  private static final int IMAGE_DURATION_SECONDS = 10;

  private final ScheduleInputService inputs;
  private final ScheduleSolver solver;

  public SchedulePlan optimize(CurrentUser user, List<UUID> campaignIds, Window window) {
    if (campaignIds == null
        || campaignIds.isEmpty()
        || campaignIds.stream().anyMatch(Objects::isNull)) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    Window planningWindow = normalize(window);

    // Đọc dữ liệu đã kiểm tra quyền trước khi chạy solver ngoài giao dịch đọc.
    List<Playback> playbacks =
        campaignIds.stream()
            .distinct()
            .map(id -> inputs.load(user, id))
            .flatMap(ScheduleOptimizationService::playbacks)
            .toList();
    return solver.solve(planningWindow, playbacks);
  }

  private static Window normalize(Window window) {
    if (window == null || window.startAt() == null || window.endAt() == null) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    // Căn mốc thời gian theo độ chính xác của PostgreSQL trước khi xếp lịch.
    var start = window.startAt().truncatedTo(ChronoUnit.MICROS);
    var end = window.endAt().truncatedTo(ChronoUnit.MICROS);
    if (!end.isAfter(start)) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    return new Window(start, end);
  }

  private static Stream<Playback> playbacks(Input input) {
    var campaign = input.campaign();
    var details = campaign.details();
    var window = new Window(details.startAt(), details.endAt());
    return input.deviceIds().stream()
        .flatMap(
            deviceId ->
                input.items().stream()
                    .map(
                        item ->
                            new Playback(
                                campaign.id(),
                                details.playlistId(),
                                item.item().id(),
                                item.item().mediaId(),
                                deviceId,
                                window,
                                durationSeconds(item))));
  }

  private static int durationSeconds(PlaybackItem item) {
    Integer duration = item.durationSeconds();
    if (duration == null && item.item().mediaType() == Type.IMAGE) {
      return IMAGE_DURATION_SECONDS;
    }
    if (duration == null || duration <= 0) {
      throw new AppException(ErrorCode.INVALID_MEDIA);
    }
    return duration;
  }
}
