package com.adsync.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.ai.application.ScheduleRequestParser.Interpretation;
import com.adsync.campaign.application.CampaignService;
import com.adsync.campaign.domain.Campaign.NameMatch;
import com.adsync.campaign.domain.Campaign.NameMatch.Candidate;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AiSchedulingPreviewServiceTest {
  private static final String REQUEST = "Xếp lịch Tết Vui ngày mai từ 8h đến 10h";
  private static final ZonedDateTime REFERENCE =
      ZonedDateTime.parse("2026-12-18T00:15:00+07:00[Asia/Ho_Chi_Minh]");
  private static final Instant START = Instant.parse("2026-12-19T01:00:00Z");
  private static final Instant END = Instant.parse("2026-12-19T03:00:00Z");

  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "advertiser@example.test", "Advertiser", Role.USER);
  private final CampaignService campaigns = mock(CampaignService.class);
  private final ScheduleRequestParser parser = mock(ScheduleRequestParser.class);
  private final AiSchedulingPreviewService service =
      new AiSchedulingPreviewService(parser, campaigns);

  @Test
  void returnsMatchesFromTheAuthenticatedAccountAlongWithTheProposedTime() {
    var names = List.of("Tết Vui");
    var match = new NameMatch("Tết Vui", List.of(candidate()));
    when(parser.parse(REQUEST, REFERENCE)).thenReturn(new Interpretation(names, START, END));
    when(campaigns.matchOwnedNames(user, names)).thenReturn(List.of(match));

    var preview = service.preview(user, REQUEST, REFERENCE);

    assertThat(preview.campaigns()).containsExactly(match);
    assertThat(preview.startAt()).isEqualTo(START);
    assertThat(preview.endAt()).isEqualTo(END);
    assertThat(preview.needsClarification()).isFalse();
    var order = inOrder(parser, campaigns);
    order.verify(parser).parse(REQUEST, REFERENCE);
    order.verify(campaigns).matchOwnedNames(user, names);
  }

  @Test
  void requiresClarificationWhenCampaignsAreAmbiguousOrMissing() {
    var names = List.of("Tết Vui", "Mùa Hè");
    var ambiguous = new NameMatch("Tết Vui", List.of(candidate(), candidate()));
    var missing = new NameMatch("Mùa Hè", List.of());
    when(parser.parse(REQUEST, REFERENCE)).thenReturn(new Interpretation(names, START, END));
    when(campaigns.matchOwnedNames(user, names)).thenReturn(List.of(ambiguous, missing));

    var preview = service.preview(user, REQUEST, REFERENCE);

    assertThat(preview.campaigns()).containsExactly(ambiguous, missing);
    assertThat(preview.needsClarification()).isTrue();
  }

  @Test
  void requiresClarificationWhenTheParserProvidesNoNames() {
    when(parser.parse(REQUEST, REFERENCE)).thenReturn(new Interpretation(List.of(), START, END));

    assertThat(service.preview(user, REQUEST, REFERENCE).needsClarification()).isTrue();
  }

  @Test
  void requiresClarificationWhenTheTimeWindowIsIncomplete() {
    var names = List.of("Tết Vui");
    when(parser.parse(REQUEST, REFERENCE)).thenReturn(new Interpretation(names, START, null));
    when(campaigns.matchOwnedNames(user, names))
        .thenReturn(List.of(new NameMatch("Tết Vui", List.of(candidate()))));

    var preview = service.preview(user, REQUEST, REFERENCE);

    assertThat(preview.endAt()).isNull();
    assertThat(preview.needsClarification()).isTrue();
  }

  @Test
  void rejectsUnauthenticatedRequestsBeforeCallingTheModel() {
    assertThatThrownBy(() -> service.preview(null, REQUEST, REFERENCE))
        .isInstanceOfSatisfying(
            AppException.class,
            exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    verifyNoInteractions(parser, campaigns);
  }

  @Test
  void rejectsAdminsBeforeCallingTheModel() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);

    assertThatThrownBy(() -> service.preview(admin, REQUEST, REFERENCE))
        .isInstanceOfSatisfying(
            AppException.class,
            exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(parser, campaigns);
  }

  private static Candidate candidate() {
    return new Candidate(UUID.randomUUID(), "Tết Vui", START, END);
  }
}
