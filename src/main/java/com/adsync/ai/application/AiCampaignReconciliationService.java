package com.adsync.ai.application;

import com.adsync.ai.application.CampaignReconciliation.Actual;
import com.adsync.ai.application.CampaignReconciliation.DeviceDifference;
import com.adsync.ai.application.CampaignReconciliation.Facts;
import com.adsync.ai.application.CampaignReconciliation.Planned;
import com.adsync.ai.application.CampaignReconciliation.Report;
import com.adsync.ai.application.CampaignReconciliation.Step;
import com.adsync.ai.application.CampaignReconciliation.Target;
import com.adsync.ai.application.CampaignReconciliation.Window;
import com.adsync.campaign.application.CampaignService;
import com.adsync.campaign.domain.Campaign.Detail;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceScheduleEvidence;
import com.adsync.device.application.DeviceScheduleEvidence.DevicePlan;
import com.adsync.device.application.PlaybackLogQueryService;
import com.adsync.device.application.PlaybackLogQueryService.CompletedByDevice;
import com.adsync.identity.application.CurrentUser;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Service
@RequiredArgsConstructor
public class AiCampaignReconciliationService {
  private static final Instant FIRST_PERIOD_DATE = Instant.parse("-4712-01-01T00:00:00Z");
  private static final Instant LAST_PERIOD_DATE = Instant.parse("+294276-12-31T23:59:59.999999Z");
  private final CampaignService campaigns;
  private final DeviceScheduleEvidence scheduleEvidence;
  private final PlaybackLogQueryService playbackLogs;
  private final CampaignReconciliationCommentary commentary;
  private final CampaignReconciliationSessions sessions;

  public Flux<Update> reconcile(
      CurrentUser user, UUID campaignId, Instant from, Instant to, String note, Instant now) {
    var window = validateWindow(from, to);
    // Kiểm tra quyền sở hữu trước khi truy vấn lịch, nhật ký hoặc gọi mô hình.
    Detail campaign = campaigns.get(user, campaignId);
    return Flux.defer(
        () -> new Run(user, campaign, window, note == null ? "" : note.strip(), now).events());
  }

  private static Window validateWindow(Instant from, Instant to) {
    var start = from.truncatedTo(ChronoUnit.MICROS);
    var end = to.truncatedTo(ChronoUnit.MICROS);
    if (!end.isAfter(start) || start.isBefore(FIRST_PERIOD_DATE) || end.isAfter(LAST_PERIOD_DATE)) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    return new Window(start, end);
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
    private final Detail campaign;
    private final Window window;
    private final String note;
    private final Instant now;
    private final EnumMap<Step, String> explanations = new EnumMap<>(Step.class);
    private Target target;
    private Planned planned;
    private Actual actual;
    private List<DevicePlan> plans;
    private List<CompletedByDevice> completed;
    private List<DeviceDifference> differences;

    Flux<Update> events() {
      return Flux.concat(
          Mono.just(new Update.Period(window)),
          step(Step.TARGET, this::target),
          step(Step.PLANNED, this::planned),
          step(Step.COMPLETED, this::actual),
          step(Step.DIFFERENCES, this::differences),
          Mono.just(new Update.Saving()),
          Mono.fromCallable(this::save).subscribeOn(Schedulers.boundedElastic()));
    }

    private Flux<Update> step(Step step, Supplier<?> measure) {
      return Flux.concat(
          Mono.just(new Update.Progress(step, "started")),
          Mono.fromCallable(measure::get)
              .subscribeOn(Schedulers.boundedElastic())
              .flatMapMany(
                  evidence ->
                      Flux.concat(
                          Flux.just(
                              new Update.Progress(step, "completed"),
                              new Update.Metrics(step, evidence)),
                          explain(step, modelEvidence(step, evidence)))));
    }

    private Object modelEvidence(Step step, Object evidence) {
      return switch (step) {
        case TARGET ->
            new TargetEvidence(
                target.name(), target.playTarget(), target.startAt(), target.endAt());
        case DIFFERENCES -> modelDifferences();
        case PLANNED, COMPLETED -> evidence;
      };
    }

    private Flux<Update> explain(Step step, Object evidence) {
      var text = new StringBuilder();
      return Flux.defer(() -> commentary.explain(step, evidence, note))
          .skipWhile(String::isBlank)
          .switchIfEmpty(Flux.error(new AppException(ErrorCode.AI_INVALID_RESPONSE)))
          .map(
              token -> {
                text.append(token);
                return (Update) new Update.Token(step, token);
              })
          .doOnComplete(() -> explanations.put(step, text.toString()));
    }

    private Target target() {
      var details = campaign.campaign().details();
      target =
          new Target(
              campaign.campaign().id(),
              details.name(),
              Objects.toString(details.targetPlayCount(), null),
              details.startAt(),
              details.endAt());
      return target;
    }

    private Planned planned() {
      plans =
          scheduleEvidence.countCampaignPlan(user, target.campaignId(), window.from(), window.to());
      Set<UUID> targetIds = Set.copyOf(campaign.deviceIds());
      long targetsCovered =
          plans.stream()
              .filter(plan -> targetIds.contains(plan.deviceId()))
              .filter(
                  plan ->
                      plan.evidenceFrom() != null && !plan.evidenceFrom().isAfter(window.from()))
              .count();
      planned =
          new Planned(
              plans.stream().mapToLong(DevicePlan::planned).sum(),
              plans.stream().filter(plan -> plan.planned() > 0).count(),
              targetIds.size() - targetsCovered);
      return planned;
    }

    private Actual actual() {
      Instant through = now.isBefore(target.endAt()) ? now : target.endAt();
      completed =
          playbackLogs.countCompletedByCampaignAndDevice(
              user, target.campaignId(), window.from(), window.to(), target.startAt(), through);
      long towardTarget = completed.stream().mapToLong(CompletedByDevice::towardTarget).sum();
      Long goal = campaign.campaign().details().targetPlayCount();
      actual =
          new Actual(
              completed.stream().mapToLong(CompletedByDevice::inPeriod).sum(),
              towardTarget,
              goal == null ? null : Long.toString(Math.max(0, goal - towardTarget)),
              through);
      return actual;
    }

    private List<DeviceDifference> differences() {
      var byDevice =
          completed.stream()
              .collect(Collectors.toMap(CompletedByDevice::deviceId, Function.identity()));
      var rows = new LinkedHashMap<UUID, DeviceDifference>();
      Set<UUID> targets = Set.copyOf(campaign.deviceIds());
      for (DevicePlan plan : plans) {
        var evidence = byDevice.get(plan.deviceId());
        long played = evidence == null ? 0 : evidence.inPeriod();
        if (targets.contains(plan.deviceId()) || plan.planned() > 0 || played > 0) {
          rows.put(
              plan.deviceId(),
              new DeviceDifference(
                  plan.deviceId(),
                  plan.deviceName(),
                  plan.planned(),
                  played,
                  played - plan.planned(),
                  plan.evidenceFrom()));
        }
      }
      // Giữ lượt hoàn tất đã đọc nếu danh mục thiết bị thay đổi giữa hai bước báo cáo.
      for (CompletedByDevice evidence : completed) {
        if (evidence.inPeriod() > 0) {
          rows.putIfAbsent(
              evidence.deviceId(),
              new DeviceDifference(
                  evidence.deviceId(),
                  evidence.deviceName(),
                  0,
                  evidence.inPeriod(),
                  evidence.inPeriod(),
                  null));
        }
      }
      differences =
          rows.values().stream()
              .sorted(
                  Comparator.<DeviceDifference>comparingLong(row -> Math.abs(row.difference()))
                      .reversed()
                      .thenComparing(DeviceDifference::name)
                      .thenComparing(DeviceDifference::deviceId))
              .toList();
      return differences;
    }

    private Map<String, Object> modelDifferences() {
      var rows =
          differences.stream()
              .limit(6)
              .map(
                  row ->
                      new DeviceEvidence(
                          row.name(),
                          row.planned(),
                          row.completed(),
                          row.difference(),
                          row.scheduleEvidenceFrom() != null
                              && !row.scheduleEvidenceFrom().isAfter(window.from())))
              .toList();
      return Map.of(
          "planned", planned, "actual", actual, "deviceCount", differences.size(), "devices", rows);
    }

    private Update save() {
      var id = UUID.randomUUID();
      var facts = new Facts(target, planned, actual, differences);
      sessions.save(
          user, new CampaignReconciliation(id, window, new Report(facts, explanations, note)));
      return new Update.Saved(id);
    }
  }

  private record TargetEvidence(String name, String playTarget, Instant startAt, Instant endAt) {}

  private record DeviceEvidence(
      String name, long planned, long completed, long difference, boolean fullScheduleEvidence) {}
}
