package com.adsync.ai.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.adsync.ai.application.AiScheduleDraftExplanationService;
import com.adsync.ai.application.AiScheduleDraftExplanationService.Facts;
import com.adsync.ai.application.ScheduleDraftCommentary;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.adsync.scheduling.application.ScheduleQueries;
import com.adsync.scheduling.application.ScheduleQueryService;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import com.adsync.scheduling.domain.ScheduleVersion.Entry;
import com.adsync.scheduling.domain.ScheduleVersion.EntryStatus;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import reactor.core.publisher.Flux;

class AiScheduleDraftExplanationControllerTest {
  private static final String PATH = "/api/v1/ai/scheduling/drafts/{draftId}/explanation";
  private static final Instant START = Instant.parse("2026-12-19T01:00:00Z");
  private static final Instant END = START.plusSeconds(3600);
  private static final String SCORE = "0hard/42soft";

  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "advertiser@example.test", "Advertiser", Role.USER);
  private final ScheduleVersion version =
      new ScheduleVersion(UUID.randomUUID(), 7, Status.DRAFT, SCORE, user.id(), START, null, null);
  private final ScheduleQueries schedules = mock(ScheduleQueries.class);
  private final ScheduleDraftCommentary commentary = mock(ScheduleDraftCommentary.class);
  private final AiScheduleDraftExplanationService explanations =
      new AiScheduleDraftExplanationService(new ScheduleQueryService(schedules), commentary);
  private final AiScheduleDraftExplanationController controller =
      new AiScheduleDraftExplanationController(explanations);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(controller)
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
  void streamsTokensFromTheSavedVersionMetrics() throws Exception {
    var campaignId = UUID.randomUUID();
    var deviceId = UUID.randomUUID();
    save(
        List.of(
            entry(campaignId, deviceId, START, START.plusSeconds(20)),
            entry(UUID.randomUUID(), UUID.randomUUID(), START.plusSeconds(6), END),
            entry(campaignId, deviceId, START.plusSeconds(20), START.plusSeconds(40))));
    when(commentary.explain(new Facts(7, 3, 2, 2, START, END, SCORE)))
        .thenReturn(Flux.just("Bản nháp có ba lượt", " phát dự kiến."));

    assertThat(streamResponse())
        .containsSubsequence(
            "event:token", "Bản nháp có ba lượt", "event:token", " phát dự kiến.", "event:done")
        .doesNotContain("event:error");
  }

  @Test
  void sendsAnErrorWhenTheModelFailsAfterAToken() throws Exception {
    save(List.of());
    when(commentary.explain(new Facts(7, 0, 0, 0, null, null, SCORE)))
        .thenReturn(
            Flux.concat(
                Flux.just("Bản nháp"),
                Flux.error(new AppException(ErrorCode.AI_PROVIDER_UNAVAILABLE))));

    assertThat(streamResponse())
        .containsSubsequence("event:token", "event:error", "AI_PROVIDER_UNAVAILABLE")
        .doesNotContain("event:done");
  }

  @Test
  void reportsBlankModelOutput() throws Exception {
    save(List.of());
    when(commentary.explain(any())).thenReturn(Flux.just(" ", "\n"));

    assertThat(streamResponse())
        .containsSubsequence("event:error", "AI_INVALID_RESPONSE")
        .doesNotContain("event:token", "event:done");
  }

  @Test
  void rejectsAVersionOutsideTheCallersScopeBeforeStartingTheStream() {
    var other = new CurrentUser(UUID.randomUUID(), "other@example.test", "Other", Role.USER);
    when(schedules.findOwnedDetail(version.id(), other.id())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> controller.explain(other, version.id()))
        .isInstanceOfSatisfying(
            AppException.class,
            failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.SCHEDULE_NOT_FOUND));
    verifyNoInteractions(commentary);
  }

  @Test
  void rejectsAdminBeforeReadingTheSchedule() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);

    assertThatThrownBy(() -> controller.explain(admin, version.id()))
        .isInstanceOfSatisfying(
            AppException.class,
            failure -> assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(schedules, commentary);
  }

  private String streamResponse() throws Exception {
    var started =
        mvc.perform(post(PATH, version.id()).accept(MediaType.TEXT_EVENT_STREAM))
            .andExpect(request().asyncStarted())
            .andReturn();
    return mvc.perform(asyncDispatch(started))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
        .andExpect(header().string("X-Accel-Buffering", "no"))
        .andReturn()
        .getResponse()
        .getContentAsString(StandardCharsets.UTF_8);
  }

  private void save(List<Entry> entries) {
    when(schedules.findOwnedDetail(version.id(), user.id()))
        .thenReturn(Optional.of(new Detail(version, entries)));
  }

  private static Entry entry(UUID campaignId, UUID deviceId, Instant startAt, Instant endAt) {
    return new Entry(
        UUID.randomUUID(),
        deviceId,
        campaignId,
        UUID.randomUUID(),
        UUID.randomUUID(),
        startAt,
        endAt,
        EntryStatus.PLANNED);
  }
}
