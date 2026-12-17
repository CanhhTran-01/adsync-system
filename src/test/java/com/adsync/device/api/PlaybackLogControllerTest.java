package com.adsync.device.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.adsync.device.api.PlaybackLogController.Item;
import com.adsync.device.api.PlaybackLogController.PlaybackLogPage;
import com.adsync.device.application.PlaybackLogQueryService;
import com.adsync.device.domain.PlaybackEvent;
import com.adsync.device.domain.PlaybackEvent.Filter;
import com.adsync.device.domain.PlaybackEvent.Log;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PlaybackLogControllerTest {
  private final PlaybackLogQueryService logs = mock(PlaybackLogQueryService.class);
  private final PlaybackLogController controller = new PlaybackLogController(logs);
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "User", Role.USER);

  @Test
  void returnsPlaybackFieldsAndPaginationMetadataForTheAuthenticatedUser() {
    UUID deviceId = UUID.randomUUID();
    Instant start = Instant.parse("2026-12-16T10:00:00Z");
    Instant end = start.plusSeconds(10);
    var event =
        new PlaybackEvent(
            UUID.randomUUID(), UUID.randomUUID(), null, null, start, end, "COMPLETED", 0);
    var log = new Log(UUID.randomUUID(), deviceId, event, end.plusSeconds(10));
    var page = PageRequest.of(1, 2);
    when(logs.list(user, new Filter(deviceId, start, end), page))
        .thenReturn(new PageImpl<>(List.of(log), page, 3));

    assertThat(controller.list(user, deviceId, start, end, 1, 2))
        .isEqualTo(
            new PlaybackLogPage(
                List.of(
                    new Item(
                        log.id(),
                        event.eventId(),
                        deviceId,
                        event.mediaId(),
                        null,
                        null,
                        start,
                        end,
                        event.result(),
                        log.receivedAt())),
                1,
                2,
                3,
                2));
  }

  @Test
  void keepsTheTotalWhenTheRequestedPageIsPastTheLastRow() {
    var page = PageRequest.of(4, 20);
    when(logs.list(user, new Filter(null, null, null), page))
        .thenReturn(new PageImpl<>(List.of(), page, 12));

    assertThat(controller.list(user, null, null, null, 4, 20))
        .isEqualTo(new PlaybackLogPage(List.of(), 4, 20, 12, 1));
  }

  @Test
  void bindsTheHttpFiltersInUtcAndUsesTheDefaultPage() throws Exception {
    var deviceId = UUID.randomUUID();
    var from = Instant.parse("2026-12-16T10:00:00Z");
    var to = Instant.parse("2026-12-16T11:00:00Z");
    var filter = new Filter(deviceId, from, to);
    var page = PageRequest.of(0, 20);
    when(logs.list(user, filter, page)).thenReturn(Page.empty(page));
    var mvc =
        MockMvcBuilders.standaloneSetup(controller)
            .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
            .build();
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
        UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
    SecurityContextHolder.setContext(context);
    try {
      mvc.perform(
              get("/api/v1/playback-logs")
                  .param("deviceId", deviceId.toString())
                  .param("from", "2026-12-16T17:00:00+07:00")
                  .param("to", to.toString()))
          .andExpect(status().isOk());
    } finally {
      SecurityContextHolder.clearContext();
    }
    verify(logs).list(user, filter, page);
  }
}
