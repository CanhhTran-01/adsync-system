package com.adsync.scheduling.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.content.domain.Playlist.PlaybackItem;
import com.adsync.identity.application.CurrentUser;
import com.adsync.scheduling.application.ScheduleInputService.Input;
import com.adsync.scheduling.domain.SchedulePlan;
import com.adsync.scheduling.domain.SchedulePlan.PlayTarget;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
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
  private static final int MAX_REPEAT_CANDIDATES_PER_CAMPAIGN = 128;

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
    List<Input> campaignInputs =
        campaignIds.stream().distinct().map(id -> inputs.load(user, id)).toList();

    // Dùng mức thấp nhất làm mốc để mọi lượt có trọng số dương, kể cả khi priority âm.
    int lowestPriority =
        campaignInputs.stream()
            .mapToInt(input -> input.campaign().details().priority())
            .min()
            .orElseThrow(); // an toàn vì đã đảm bảo không rỗng tại bước đầu
    List<Playback> playbacks =
        campaignInputs.stream()
            .flatMap(input -> playbacks(input, lowestPriority, planningWindow))
            .toList();
    return solver.solve(planningWindow, playbacks);
  }

  private static Stream<Playback> playbacks(
      Input input, int lowestPriority, Window planningWindow) {
    var campaign = input.campaign();
    var details = campaign.details();
    var window = new Window(details.startAt(), details.endAt());

    long priorityWeight =
        1L + details.priority() - lowestPriority; // priority min luôn có trọng số bằng 1
    var target =
        new PlayTarget(campaign.id(), Objects.requireNonNullElse(details.targetPlayCount(), 0L));

    List<Playback> result = new ArrayList<>();
    for (var deviceId : input.deviceIds()) { // vòng ngoài: từng thiết bị
      for (var item : input.items()) { // vòng trong: từng item
        result.add(
            new Playback(
                target,
                details.playlistId(),
                item.item().id(),
                item.item().mediaId(),
                deviceId,
                window,
                durationSeconds(item),
                priorityWeight,
                false));
      }
    }
    if (target.count() > 1 && !result.isEmpty()) {
      var templates = result.subList(0, input.items().size());
      result.addAll(
          repeatCandidates(templates, input.deviceIds(), availableSeconds(window, planningWindow)));
    }
    return result.stream();
  }

  private static List<Playback> repeatCandidates(
      List<Playback> templates, List<UUID> devices, long availableSeconds) {
    // Lặp media ngắn nhất để tận dụng thời gian còn lại trên từng thiết bị.
    var shortest =
        templates.stream().min(Comparator.comparingInt(Playback::durationSeconds)).orElseThrow();
    long playsPerDevice = availableSeconds / shortest.durationSeconds();
    if (playsPerDevice < 2) {
      return List.of();
    }

    long repeatsPerDevice = Math.min(shortest.target().count(), playsPerDevice) - 1;
    long boundedPerDevice = Math.min(MAX_REPEAT_CANDIDATES_PER_CAMPAIGN, repeatsPerDevice);
    int limit =
        (int) Math.min(MAX_REPEAT_CANDIDATES_PER_CAMPAIGN, boundedPerDevice * devices.size());

    List<Playback> repeats = new ArrayList<>(limit);
    for (int index = 0; index < limit; index++) {
      repeats.add(shortest.repeatOn(devices.get(index % devices.size())));
    }
    return repeats;
  }

  private static long availableSeconds(Window campaign, Window planning) {
    var start =
        campaign.startAt().isAfter(planning.startAt()) ? campaign.startAt() : planning.startAt();
    var end = campaign.endAt().isBefore(planning.endAt()) ? campaign.endAt() : planning.endAt();
    return Duration.between(start, end).getSeconds();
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
