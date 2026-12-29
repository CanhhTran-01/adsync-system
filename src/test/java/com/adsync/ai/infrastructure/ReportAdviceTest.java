package com.adsync.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adsync.ai.application.CampaignReconciliation;
import com.adsync.ai.application.CampaignReconciliationCommentary.Comparison;
import com.adsync.ai.application.OperationsSummary;
import com.adsync.ai.application.OperationsSummary.Step;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

class ReportAdviceTest {
  private ReportAdvice withReply(String text) {
    return withReply(Flux.just(text));
  }

  private ReportAdvice withReply(Flux<String> tokens) {
    var model = mock(ChatModel.class);
    when(model.getOptions()).thenReturn(ChatOptions.builder().build());
    when(model.stream(any(Prompt.class)))
        .thenReturn(
            tokens.map(
                text -> new ChatResponse(List.of(new Generation(new AssistantMessage(text))))));
    return new ReportAdvice(ChatClient.create(model));
  }

  @Test
  void forwardsApprovedFragmentsBeforeTheModelFinishesAndPropagatesCancellation() {
    var cancelled = new AtomicBoolean();
    var reply =
        Flux.just("Kiểm", " tra").concatWith(Flux.never()).doOnCancel(() -> cancelled.set(true));
    var text = withReply(reply).explain("Đã xong.", null, List.of("Xem lại.", "Kiểm tra lịch."));

    assertThat(text.take(4).collectList().block(Duration.ofSeconds(5)))
        .containsExactly("Đã", " xong.", " Kiểm", " tra");
    assertThat(cancelled).isTrue();
  }

  @Test
  void preservesTheChosenSentenceIfTheModelAddsAnIncorrectCountMidStream() {
    var advice = withReply(Flux.just("Kiểm", " tra lịch", " của 999 thiết bị."));
    var text =
        advice.explain("Có 3 thiết bị.", "", List.of("Kiểm tra lệnh.", "Kiểm tra lịch phát."));
    assertThat(text.reduce("", String::concat).block())
        .isEqualTo("Có 3 thiết bị. Kiểm tra lịch phát.");
  }

  @Test
  void finishesTruncatedAdviceWithoutDuplicatingThePrefixOnResubscribe() {
    var text = withReply("Xem").explain("Xong.", "", List.of("Xem lại."));
    assertThat(text.repeat(1).reduce("", String::concat).block())
        .isEqualTo("Xong. Xem lại.Xong. Xem lại.");
  }

  @Test
  void propagatesProviderFailureInsteadOfSavingACompletedReport() {
    var advice = withReply(Flux.just("Xem").concatWith(Flux.error(new IllegalStateException())));
    assertThatThrownBy(() -> advice.explain("Xong.", "", List.of("Xem lại.")).blockLast())
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.AI_PROVIDER_UNAVAILABLE));
  }

  @Test
  void neverStreamsIncorrectNumbersOrUnitsFromTheModel() {
    var facts =
        new OperationsSummary.Facts(
            new DeviceCounts(3, 1, 2),
            new ScheduleAckCounts(1, 1, 0, 0, 0),
            new PlaybackCounts(8, 7, 3));
    var service = new ChatOperationsSummaryCommentary(withReply("8 lệnh gửi lịch"));
    assertThat(service.explain(Step.SUMMARY, facts, "").reduce("", String::concat).block())
        .contains("1/3 thiết bị", "1/1 lệnh gửi lịch", "7/8 lượt phát")
        .doesNotContain("8 lệnh gửi lịch");
  }

  @Test
  void keepsAnApprovedSuggestionAndReportsMissingEvidence() {
    var service = new ChatCampaignReconciliationCommentary(withReply("2"));
    var text =
        service
            .explain(CampaignReconciliation.Step.DIFFERENCES, new Comparison(8, 6, 2, 1), "")
            .reduce("", String::concat)
            .block();
    assertThat(text).contains("-2 lượt", "thiếu bằng chứng", "Kiểm tra cả xác nhận");
  }
}
