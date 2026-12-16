package com.adsync.ai.api;

import static com.adsync.ai.api.AiServerEvents.error;
import static com.adsync.ai.api.AiServerEvents.event;

import com.adsync.ai.application.AiSchedulingPreviewService;
import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.ai.application.SchedulePreviewCommentary;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import java.time.ZonedDateTime;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Component
@RequiredArgsConstructor
@Slf4j
class AiSchedulingPreviewStream {
  private final AiSchedulingPreviewService previews;
  private final SchedulePreviewCommentary commentary;

  Flux<ServerSentEvent<Object>> open(CurrentUser user, String text, ZonedDateTime referenceTime) {
    // Tách việc gọi model đồng bộ khỏi luồng ghi SSE để gửi tiến độ ngay.
    return Flux.concat(
            Mono.just(step("campaigns", "started")),
            Mono.fromCallable(() -> previews.preview(user, text, referenceTime))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMapMany(this::previewEvents))
        .onErrorResume(error -> Mono.just(failed(error)));
  }

  private Flux<ServerSentEvent<Object>> previewEvents(Preview preview) {
    // Trả dữ liệu xác nhận ngay khi có, trong khi lời giải thích tiếp tục được stream.
    return Flux.concat(
        Flux.just(
            step("campaigns", "completed"),
            step("window", "started"),
            step("window", "completed"),
            event("preview", AiSchedulingPreviewResponse.from(preview))),
        Flux.defer(() -> commentary.explainCampaigns(preview))
            .map(text -> event("token", new Token("campaigns", text))),
        Flux.defer(() -> commentary.explainWindow(preview))
            .map(text -> event("token", new Token("window", text))),
        Mono.just(event("done", Map.of())));
  }

  private static ServerSentEvent<Object> failed(Throwable error) {
    if (error instanceof AppException exception) {
      return error(exception.getErrorCode());
    }
    log.error("Không thể gửi kết quả xem trước lịch AI", error);
    return error(ErrorCode.AI_PREVIEW_FAILED);
  }

  private static ServerSentEvent<Object> step(String name, String status) {
    return event("step", new Step(name, status));
  }

  record Step(String step, String status) {}

  record Token(String step, String text) {}
}
