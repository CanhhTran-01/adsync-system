package com.adsync.ai.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.google.genai.errors.GenAiIOException;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.web.client.ResourceAccessException;

class ChatScheduleRequestParserTest {
  private static final ZonedDateTime REFERENCE =
      ZonedDateTime.parse("2026-12-18T00:15:00+07:00[Asia/Ho_Chi_Minh]");

  private final ChatModel model = mock(ChatModel.class);
  private final ChatScheduleRequestParser parser =
      new ChatScheduleRequestParser(ChatClient.create(model));

  @Test
  void sendsTheCallerTimeZoneAndReturnsMentionedCampaignsAndUtcBounds() {
    var request = "Xếp lịch chiến dịch Mùa đông {2026} và Tết ngày mai từ 8h đến 10h";
    respond(
        """
        {
          "campaignNames": ["Mùa đông {2026}", " Tết ", "Tết", "Tên khác", null],
          "startAt": "TOMORROW 08:00",
          "endAt": "TOMORROW 10:00",
          "startTimeText": "8h",
          "endTimeText": "10h"
        }
        """);

    var interpretation = parser.parse(request, REFERENCE);

    assertThat(interpretation.campaignNames()).containsExactly("Mùa đông {2026}", "Tết");
    assertThat(interpretation.startAt()).isEqualTo(Instant.parse("2026-12-19T01:00:00Z"));
    assertThat(interpretation.endAt()).isEqualTo(Instant.parse("2026-12-19T03:00:00Z"));
    var prompt = ArgumentCaptor.forClass(Prompt.class);
    verify(model).call(prompt.capture());
    assertThat(prompt.getValue().getUserMessage().getText().lines().findFirst()).contains(request);
    assertThat(prompt.getValue().getSystemMessage().getText())
        .contains("2026-12-18T00:15+07:00", "Asia/Ho_Chi_Minh", "TOMORROW HH:mm");
  }

  @Test
  void resolvesAnExplicitLocalWindowWhenTheModelOmitsBothTimes() {
    respond(
        """
        {"campaignNames":["Tết Vui"]}
        """);

    var result = parser.parse("Xếp lịch chiến dịch Tết Vui ngày mai từ 8h đến 10h", REFERENCE);

    assertThat(result.campaignNames()).containsExactly("Tết Vui");
    assertThat(result.startAt()).isEqualTo(Instant.parse("2026-12-19T01:00:00Z"));
    assertThat(result.endAt()).isEqualTo(Instant.parse("2026-12-19T03:00:00Z"));
  }

  @Test
  void usesTheTypedClockAndDateWhenTheModelChangesThem() {
    respond(
        """
        {"campaignNames":["Tết"],"startAt":"TOMORROW 08:00","endAt":"TOMORROW 10:00",
         "startTimeText":"8h30","endTimeText":"10:15"}
        """);
    var result = parser.parse("Xếp lịch Tết hôm nay từ 8h30 tới 10:15.", REFERENCE);
    assertThat(result.startAt()).isEqualTo(Instant.parse("2026-12-18T01:30:00Z"));
    assertThat(result.endAt()).isEqualTo(Instant.parse("2026-12-18T03:15:00Z"));
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "hôm nay từ 7h đến 9h và ngày mai từ 8h đến 10h",
        "ngày mai từ 8h đến 10h UTC-8",
        "ngày mai từ 10h đến 8h",
        "ngày mai từ 8h đến 25h"
      })
  void neverInfersOneLocalWindowFromAmbiguousOrInvalidTimes(String text) {
    respond("{}");
    var result = parser.parse("Xếp lịch Tết " + text, REFERENCE);
    assertThat(result.startAt()).isNull();
    assertThat(result.endAt()).isNull();
  }

  @Test
  void usesTheDateAtAnExplicitOffsetForARelativeTime() {
    respond(
        """
        {"campaignNames": ["Tết"], "startAt": "TODAY 17:30-08:00", "endAt": "TODAY 19:00-08:00",
         "startTimeText": "17:30", "endTimeText": "19:00"}
        """);

    var interpretation =
        parser.parse("Xếp lịch Tết hôm nay từ 17:30 đến 19:00 theo giờ UTC-8", REFERENCE);

    assertThat(interpretation.startAt()).isEqualTo(Instant.parse("2026-12-18T01:30:00Z"));
    assertThat(interpretation.endAt()).isEqualTo(Instant.parse("2026-12-18T03:00:00Z"));
  }

  @Test
  void leavesAnAmbiguousLocalTimeOpenForClarification() {
    respond(
        """
        {"campaignNames": ["Tết"], "startAt": "TOMORROW 01:30", "endAt": "TOMORROW 03:00",
         "startTimeText": "1:30", "endTimeText": "3:00"}
        """);
    var reference = ZonedDateTime.parse("2026-10-31T23:00:00-04:00[America/New_York]");

    var interpretation = parser.parse("Xếp lịch Tết ngày mai từ 1:30 đến 3:00", reference);

    assertThat(interpretation.startAt()).isNull();
    assertThat(interpretation.endAt()).isEqualTo(Instant.parse("2026-11-01T08:00:00Z"));
  }

  @Test
  void retainsAValidBoundWhenTheOtherBoundIsMissingOrLacksAnOffset() {
    respond(
        """
        {"campaignNames": null, "startAt": "2026-12-19T08:00:00", "endAt": "2026-12-19T10:00:00+07:00",
         "startTimeText": "8h", "endTimeText": "10h"}
        """);

    var interpretation = parser.parse("Xếp lịch từ 8h đến 10h ngày mai", REFERENCE);

    assertThat(interpretation.campaignNames()).isEmpty();
    assertThat(interpretation.startAt()).isNull();
    assertThat(interpretation.endAt()).isEqualTo(Instant.parse("2026-12-19T03:00:00Z"));
  }

  @Test
  void dropsAnyTimeBoundWithoutItsClockPhraseInTheRequest() {
    respond(
        """
        {"campaignNames": ["Tết"], "startAt": "TODAY 08:00", "endAt": "TODAY 10:00",
         "startTimeText": "8h", "endTimeText": "10h"}
        """);

    var interpretation = parser.parse("Xếp lịch chiến dịch Tết", REFERENCE);

    assertThat(interpretation.campaignNames()).containsExactly("Tết");
    assertThat(interpretation.startAt()).isNull();
    assertThat(interpretation.endAt()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"2026-12-19T08:00:00+07:00", "2026-12-19T10:00:00.000000001+07:00"})
  void clearsTheWindowWhenItCannotHaveAPositiveDuration(String endAt) {
    respond(
        """
        {"campaignNames": ["Tết"], "startAt": "2026-12-19T10:00:00+07:00", "endAt": "%s",
         "startTimeText": "10h", "endTimeText": "8h"}
        """
            .formatted(endAt));

    var interpretation = parser.parse("Xếp lịch chiến dịch Tết từ 10h đến 8h ngày mai", REFERENCE);

    assertThat(interpretation.campaignNames()).containsExactly("Tết");
    assertThat(interpretation.startAt()).isNull();
    assertThat(interpretation.endAt()).isNull();
  }

  @Test
  void recoversFromOneMalformedResponseBeforeCreatingThePreview() {
    when(model.getOptions()).thenReturn(ChatOptions.builder().build());
    when(model.call(any(Prompt.class)))
        .thenReturn(reply("không phải JSON"), reply("{\"campaignNames\":[\"Tết Vui\"]}"));

    var result = parser.parse("Xếp lịch chiến dịch Tết Vui ngày mai từ 8h đến 10h", REFERENCE);
    assertThat(result.campaignNames()).containsExactly("Tết Vui");
    assertThat(result.startAt()).isEqualTo(Instant.parse("2026-12-19T01:00:00Z"));
    verify(model, times(2)).call(any(Prompt.class));
  }

  @ParameterizedTest
  @ValueSource(strings = {"không phải JSON", "null"})
  void reportsUnusableModelOutput(String text) {
    respond(text);

    assertThatThrownBy(() -> parser.parse("Xếp lịch chiến dịch Tết", REFERENCE))
        .isInstanceOfSatisfying(
            AppException.class,
            exception ->
                assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.AI_INVALID_RESPONSE));
    verify(model, times(2)).call(any(Prompt.class));
  }

  @ParameterizedTest
  @MethodSource("providerFailures")
  void reportsProviderFailuresWithAConsistentApplicationCode(RuntimeException failure) {
    when(model.getOptions()).thenReturn(ChatOptions.builder().build());
    when(model.call(any(Prompt.class))).thenThrow(failure);

    assertThatThrownBy(() -> parser.parse("Xếp lịch chiến dịch Tết", REFERENCE))
        .isInstanceOfSatisfying(
            AppException.class,
            exception ->
                assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.AI_PROVIDER_UNAVAILABLE));
  }

  private static Stream<RuntimeException> providerFailures() {
    return Stream.of(
        new ResourceAccessException("Read timed out"),
        new NonTransientAiException("Upstream rejected the request"),
        new GenAiIOException("Upstream connection failed"));
  }

  @Test
  void rejectsBlankRequestsBeforeCallingTheModel() {
    assertThatThrownBy(() -> parser.parse("  ", REFERENCE))
        .isInstanceOfSatisfying(
            AppException.class,
            exception ->
                assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    verifyNoInteractions(model);
  }

  private void respond(String text) {
    when(model.getOptions()).thenReturn(ChatOptions.builder().build());
    when(model.call(any(Prompt.class))).thenReturn(reply(text));
  }

  private static ChatResponse reply(String text) {
    return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
  }
}
