package com.adsync.ai.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.adsync.ai.application.AiOperationsSummaryService;
import com.adsync.ai.application.AiOperationsSummaryService.Update;
import com.adsync.ai.application.OperationsSummary.Step;
import com.adsync.ai.application.OperationsSummary.Window;
import com.adsync.ai.application.OperationsSummaryHistoryService;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceOperationsService.DeviceCounts;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import reactor.core.publisher.Flux;

class AiOperationsSummaryControllerTest {
  private static final Instant FROM = Instant.parse("2026-12-16T01:00:00Z");
  private static final Instant TO = Instant.parse("2026-12-17T01:00:00Z");
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);
  private final AiOperationsSummaryService summaries = mock(AiOperationsSummaryService.class);
  private final AiOperationsSummaryController controller =
      new AiOperationsSummaryController(summaries, mock(OperationsSummaryHistoryService.class));

  @Test
  void serializesMetricsAndSavedSessionOverSse() throws Exception {
    UUID id = UUID.randomUUID();
    when(summaries.summarize(any(), eq("ACK"), any()))
        .thenReturn(
            Flux.just(
                new Update.Period(new Window(FROM, TO)),
                new Update.Progress(Step.DEVICES, "completed"),
                new Update.Metrics(Step.DEVICES, new DeviceCounts(2, 1, 1), List.of()),
                new Update.Token(Step.DEVICES, "Một thiết bị trực tuyến."),
                new Update.Saving(),
                new Update.Saved(id)));
    var mvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();
    var started =
        mvc.perform(
                post("/api/v1/ai/operations/summary")
                    .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"note\":\"ACK\"}"))
            .andExpect(request().asyncStarted())
            .andReturn();
    var response =
        mvc.perform(asyncDispatch(started))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8);

    assertThat(response)
        .containsSubsequence(
            "event:period",
            FROM.toString(),
            "event:step",
            "DEVICES",
            "event:metrics",
            "\"online\":1",
            "\"details\":[]",
            "event:token",
            "Một thiết bị trực tuyến.",
            "event:saving",
            "event:done",
            id.toString());
  }

  @Test
  void sendsAnErrorInsteadOfDoneOnProviderFailure() {
    when(summaries.summarize(eq(user), eq(null), any()))
        .thenReturn(
            Flux.concat(
                Flux.just(new Update.Period(new Window(FROM, TO))),
                Flux.error(new AppException(ErrorCode.AI_PROVIDER_UNAVAILABLE))));

    var events =
        controller
            .summarize(user, new AiOperationsSummaryController.SummaryRequest(null))
            .getBody()
            .collectList()
            .block();

    assertThat(events).extracting(event -> event.event()).containsExactly("period", "error");
  }
}
