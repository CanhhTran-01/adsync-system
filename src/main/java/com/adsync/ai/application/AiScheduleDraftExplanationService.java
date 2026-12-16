package com.adsync.ai.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.scheduling.application.ScheduleQueryService;
import com.adsync.scheduling.domain.ScheduleVersion.Entry;
import java.time.Instant;
import java.util.Comparator;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

@Service
@RequiredArgsConstructor
public class AiScheduleDraftExplanationService {
  private final ScheduleQueryService schedules;
  private final ScheduleDraftCommentary commentary;

  public Flux<String> explain(CurrentUser user, UUID draftId) {
    // Chỉ diễn giải số liệu từ phiên bản đã lưu thuộc tài khoản đang đăng nhập.
    var draft = schedules.get(user, draftId);
    var entries = draft.entries();
    var facts =
        new Facts(
            draft.version().versionNumber(),
            entries.size(),
            entries.stream().map(Entry::campaignId).distinct().count(),
            entries.stream().map(Entry::deviceId).distinct().count(),
            entries.stream().map(Entry::startAt).min(Comparator.naturalOrder()).orElse(null),
            entries.stream().map(Entry::endAt).max(Comparator.naturalOrder()).orElse(null),
            draft.version().solverScore());
    return Flux.defer(() -> commentary.explain(facts))
        .subscribeOn(Schedulers.boundedElastic())
        .skipWhile(String::isBlank)
        .switchIfEmpty(Flux.error(new AppException(ErrorCode.AI_INVALID_RESPONSE)));
  }

  public record Facts(
      int versionNumber,
      long scheduledEntries,
      long scheduledCampaigns,
      long scheduledDevices,
      Instant firstStartAt,
      Instant lastEndAt,
      String solverScore) {}
}
