package com.adsync.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adsync.ai.application.CampaignReconciliation;
import com.adsync.ai.application.CampaignReconciliationCommentary.Comparison;
import com.adsync.ai.application.OperationsSummary;
import com.adsync.ai.application.OperationsSummary.Step;
import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.device.application.DeviceOperationsService.PlaybackCounts;
import com.adsync.device.application.DeviceOperationsService.ScheduleAckCounts;
import java.util.List;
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
    var model = mock(ChatModel.class);
    when(model.getOptions()).thenReturn(ChatOptions.builder().build());
    when(model.stream(any(Prompt.class)))
        .thenReturn(
            Flux.just(new ChatResponse(List.of(new Generation(new AssistantMessage(text))))));
    return new ReportAdvice(ChatClient.create(model));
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
