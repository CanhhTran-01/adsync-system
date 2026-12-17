package com.adsync.ai.application;

import com.adsync.ai.application.OperationsSummary.Facts;
import com.adsync.ai.application.OperationsSummary.Report;
import com.adsync.ai.application.OperationsSummary.Step;
import com.adsync.ai.application.OperationsSummary.Window;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceOperationsService;
import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import com.adsync.identity.application.CurrentUser;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Service
@RequiredArgsConstructor
public class AiOperationsSummaryService {
  private final DeviceOperationsService devices;
  private final OperationsSummaryCommentary commentary;
  private final OperationsSummarySessions sessions;

  public Flux<Update> summarize(CurrentUser user, String note, Instant now) {
    Instant end = now.truncatedTo(ChronoUnit.MICROS);
    var window = new Window(end.minus(Duration.ofHours(24)), end);
    return Flux.defer(() -> new Run(user, window, note == null ? "" : note.strip()).events());
  }

  public sealed interface Update {
    record Period(Window window) implements Update {}

    record Progress(Step step, String status) implements Update {}

    record Metrics(Step step, Object counts) implements Update {}

    record Token(Step step, String text) implements Update {}

    record Saving() implements Update {}

    record Saved(UUID id) implements Update {}
  }

  @RequiredArgsConstructor
  private class Run {
    private final CurrentUser user;
    private final Window window;
    private final String note;
    private final EnumMap<Step, String> explanations = new EnumMap<>(Step.class);
    private DeviceCounts deviceCounts;
    private ScheduleAckCounts ackCounts;
    private PlaybackCounts playbackCounts;

    Flux<Update> events() {
      return Flux.concat(
          Mono.just(new Update.Period(window)),
          step(Step.DEVICES, () -> deviceCounts = devices.summarizeStatus(user, window.to())),
          step(
              Step.ACKNOWLEDGEMENTS,
              () -> ackCounts = devices.summarizeScheduleAcks(user, window.from(), window.to())),
          step(
              Step.PLAYBACK,
              () -> playbackCounts = devices.summarizePlayback(user, window.from(), window.to())),
          step(Step.SUMMARY, this::facts),
          Mono.just(new Update.Saving()),
          Mono.fromCallable(this::save).subscribeOn(Schedulers.boundedElastic()));
    }

    private Flux<Update> step(Step step, Supplier<?> collect) {
      // Gửi trạng thái và số liệu ngay khi sẵn sàng, rồi mới bắt đầu lời bình của bước đó.
      return Flux.concat(
          Mono.just(new Update.Progress(step, "started")),
          Mono.fromCallable(collect::get)
              .subscribeOn(Schedulers.boundedElastic())
              .flatMapMany(
                  facts ->
                      Flux.concat(
                          Mono.just(new Update.Progress(step, "completed")),
                          step == Step.SUMMARY
                              ? Mono.empty()
                              : Mono.just(new Update.Metrics(step, facts)),
                          explain(step, facts))));
    }

    private Flux<Update> explain(Step step, Object facts) {
      var text = new StringBuilder();
      return Flux.defer(() -> commentary.explain(step, facts, note))
          .skipWhile(String::isBlank)
          .switchIfEmpty(Flux.error(new AppException(ErrorCode.AI_INVALID_RESPONSE)))
          .map(
              token -> {
                text.append(token);
                return (Update) new Update.Token(step, token);
              })
          .doOnComplete(() -> explanations.put(step, text.toString()));
    }

    private Facts facts() {
      return new Facts(deviceCounts, ackCounts, playbackCounts);
    }

    private Update save() {
      var id = UUID.randomUUID();
      sessions.save(
          user, new OperationsSummary(id, window, new Report(facts(), explanations, note)));
      return new Update.Saved(id);
    }
  }
}
