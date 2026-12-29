package com.adsync.scheduling.infrastructure.timefold;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Chọn giữa các lịch đồng điểm sau khi Timefold đã quyết định số lượt trên từng thiết bị. */
final class PlaybackSpacing {
  private PlaybackSpacing() {}

  static boolean spread(List<ScheduleAssignment> assignments) {
    var screens =
        assignments.stream()
            .filter(a -> a.getStartAt() != null)
            .sorted(Comparator.comparing(ScheduleAssignment::getStartAt))
            .collect(Collectors.groupingBy(a -> a.getPlayback().deviceId()));
    boolean changed = false;
    for (var screen : screens.values()) {
      var busy = new TreeMap<Instant, Instant>();
      screen.forEach(a -> busy.put(a.getStartAt(), a.endAt()));
      var campaigns =
          screen.stream()
              .filter(a -> a.getPlayback().target().count() > 1)
              .collect(
                  Collectors.groupingBy(
                      a -> a.getPlayback().campaignId(), LinkedHashMap::new, Collectors.toList()));
      for (var plays : campaigns.values()) {
        if (plays.size() > 1) changed |= spreadCampaign(plays, busy);
      }
    }
    return changed;
  }

  private static boolean spreadCampaign(
      List<ScheduleAssignment> plays, NavigableMap<Instant, Instant> busy) {
    var first = plays.getFirst();
    var range = first.getStartTimes();
    Instant start = range.get(0);
    Instant end = range.get(range.getSize() - 1).plusSeconds(first.getPlayback().durationSeconds());
    long duration = plays.stream().mapToLong(a -> a.getPlayback().durationSeconds()).sum();
    long spare = Duration.between(start, end).getSeconds() - duration;
    if (spare <= 0) return false;

    // Chia phần trống thành các khoảng sau mỗi lượt, kể cả lượt cuối.
    // Dời từ cuối về đầu để không đảo thứ tự hay đẩy lượt khác ra khỏi lịch.
    boolean changed = false;
    Instant next = end;
    int count = plays.size();
    for (int i = count - 1; i > 0; i--) {
      var play = plays.get(i);
      int seconds = play.getPlayback().durationSeconds();
      duration -= seconds;
      long gap = (spare / count) * i + (spare % count) * i / count;
      Instant desired = start.plusSeconds(duration + gap);
      Instant latest = next.minusSeconds(seconds);
      if (desired.isAfter(latest)) desired = latest;
      if (desired.isAfter(play.getStartAt())) changed |= moveLater(play, desired, busy);
      next = play.getStartAt();
    }
    return changed;
  }

  private static boolean moveLater(
      ScheduleAssignment play, Instant desired, NavigableMap<Instant, Instant> busy) {
    var original = play.getStartAt();
    int seconds = play.getPlayback().durationSeconds();
    busy.remove(original);
    // Nếu mốc lý tưởng bị chiếm, lùi về chỗ trống gần nhất hoặc giữ mốc cũ.
    while (desired.isAfter(original)) {
      var obstacle = busy.lowerEntry(desired.plusSeconds(seconds));
      if (obstacle == null || !obstacle.getValue().isAfter(desired)) {
        if (play.getStartTimes().contains(desired)) play.setStartAt(desired);
        break;
      }
      desired = obstacle.getKey().minusSeconds(seconds);
    }
    busy.put(play.getStartAt(), play.endAt());
    return !original.equals(play.getStartAt());
  }
}
