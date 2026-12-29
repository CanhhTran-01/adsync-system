package com.adsync.ai.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.adsync.ai.application.AiSchedulingHistory;
import com.adsync.ai.application.AiSchedulingPreviewService;
import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.ai.application.AiSchedulingSession.Analysis;
import com.adsync.ai.application.SchedulePreviewCommentary;
import com.adsync.campaign.domain.Campaign.NameMatch;
import com.adsync.campaign.domain.Campaign.NameMatch.Candidate;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import reactor.core.publisher.Flux;
import tools.jackson.databind.json.JsonMapper;

class AiSchedulingPreviewControllerTest {
  private static final String PATH = "/api/v1/ai/scheduling/preview";
  private static final String TEXT = "Xếp lịch Tết Vui ngày mai từ 8h";
  private static final String TIME_ZONE = "Asia/Ho_Chi_Minh";
  private static final Instant START = Instant.parse("2026-12-19T01:00:00Z");
  private static final Instant END = Instant.parse("2026-12-20T03:00:00Z");

  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "advertiser@example.test", "Advertiser", Role.USER);
  private final AiSchedulingPreviewService previews = mock(AiSchedulingPreviewService.class);
  private final SchedulePreviewCommentary commentary = mock(SchedulePreviewCommentary.class);
  private final AiSchedulingHistory history = mock(AiSchedulingHistory.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new AiSchedulingPreviewController(
                  new AiSchedulingPreviewStream(previews, commentary, history)))
          .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
          .build();

  @BeforeEach
  void authenticate() {
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
        UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    SecurityContextHolder.setContext(context);
  }

  @AfterEach
  void clearAuthentication() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void bindsTheTimeZoneAndReturnsTheClarificationData() throws Exception {
    var first = new Candidate(UUID.randomUUID(), "Tết Vui", START, END);
    var second = new Candidate(UUID.randomUUID(), "Tết Vui", END, END.plusSeconds(3600));
    var preview =
        new Preview(
            List.of(
                new NameMatch("Tết Vui", List.of(first, second)),
                new NameMatch("Mùa Hè", List.of())),
            START,
            null);
    when(previews.preview(eq(user), eq(TEXT), any(ZonedDateTime.class))).thenReturn(preview);
    when(commentary.explainCampaigns(preview)).thenReturn(Flux.just("Hai ", "chiến dịch."));
    when(commentary.explainWindow(preview, ZoneId.of(TIME_ZONE)))
        .thenReturn(Flux.just("Cần giờ kết thúc."));
    var sessionId = UUID.randomUUID();
    when(history.saveAnalysis(eq(user), any(Instant.class), any(Analysis.class)))
        .thenReturn(sessionId);
    var before = Instant.now();

    var body = streamResponse();
    assertThat(body.lines().filter(line -> line.startsWith("event:")))
        .containsExactly(
            "event:step",
            "event:step",
            "event:preview",
            "event:token",
            "event:token",
            "event:step",
            "event:step",
            "event:token",
            "event:done");
    var data = new JsonMapper().readTree(eventData(body, "preview"));
    assertThat(data.path("needsClarification").asBoolean()).isTrue();
    assertThat(data.path("startAt").asText()).isEqualTo(START.toString());
    assertThat(data.path("endAt").isNull()).isTrue();
    assertThat(data.at("/campaigns/0/status").asText()).isEqualTo("AMBIGUOUS");
    assertThat(data.at("/campaigns/0/candidates/0/campaignId").asText())
        .isEqualTo(first.id().toString());
    assertThat(data.at("/campaigns/1/status").asText()).isEqualTo("NOT_FOUND");
    assertThat(new JsonMapper().readTree(eventData(body, "token")).path("text").asText())
        .isEqualTo("Hai ");
    assertThat(new JsonMapper().readTree(eventData(body, "done")).path("id").asText())
        .isEqualTo(sessionId.toString());

    var time = ArgumentCaptor.forClass(ZonedDateTime.class);
    verify(previews).preview(eq(user), eq(TEXT), time.capture());
    assertThat(time.getValue().getZone()).isEqualTo(ZoneId.of(TIME_ZONE));
    assertThat(time.getValue().toInstant()).isBetween(before, Instant.now());
    verify(history)
        .saveAnalysis(
            user,
            time.getValue().toInstant(),
            new Analysis(TEXT, preview, "Hai chiến dịch.", "Cần giờ kết thúc."));
  }

  @Test
  void streamsAnErrorAfterTheInitialProgressWhenTheProviderFails() throws Exception {
    when(previews.preview(eq(user), eq(TEXT), any(ZonedDateTime.class)))
        .thenThrow(new AppException(ErrorCode.AI_PROVIDER_UNAVAILABLE));

    var body = streamResponse();

    assertThat(body).containsSubsequence("event:step", "event:error").doesNotContain("event:done");
    var data = new JsonMapper().readTree(eventData(body, "error"));
    assertThat(data.path("code").asText()).isEqualTo("AI_PROVIDER_UNAVAILABLE");
    assertThat(data.path("status").asInt()).isEqualTo(503);
    verifyNoInteractions(commentary);
    verifyNoInteractions(history);
  }

  private String streamResponse() throws Exception {
    var started =
        mvc.perform(
                post(PATH)
                    .accept(MediaType.TEXT_EVENT_STREAM)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"text\":\"%s\",\"timeZone\":\"%s\"}".formatted(TEXT, TIME_ZONE)))
            .andExpect(request().asyncStarted())
            .andReturn();
    return mvc.perform(asyncDispatch(started))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
        .andReturn()
        .getResponse()
        .getContentAsString(StandardCharsets.UTF_8);
  }

  private static String eventData(String response, String event) {
    return response
        .lines()
        .dropWhile(line -> !line.equals("event:" + event))
        .skip(1)
        .findFirst()
        .orElseThrow()
        .substring("data:".length());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{\"text\":\" \" ,\"timeZone\":\"Asia/Ho_Chi_Minh\"}",
        "{\"text\":\"Xếp lịch\"}",
        "{\"text\":\"Xếp lịch\",\"timeZone\":\"Invalid/Zone\"}"
      })
  void rejectsInvalidPreviewRequests(String body) throws Exception {
    mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(previews);
  }

  @Test
  void rejectsAnOversizedPreviewRequest() throws Exception {
    var body =
        """
        {"text":"%s","timeZone":"%s"}
        """
            .formatted("a".repeat(2001), TIME_ZONE);

    mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(previews);
  }
}
