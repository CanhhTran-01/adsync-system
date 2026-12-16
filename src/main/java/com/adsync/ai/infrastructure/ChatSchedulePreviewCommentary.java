package com.adsync.ai.infrastructure;

import com.adsync.ai.application.AiSchedulingPreviewService.Preview;
import com.adsync.ai.application.SchedulePreviewCommentary;
import com.adsync.campaign.domain.Campaign.NameMatch.MatchStatus;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

@Component
@RequiredArgsConstructor
class ChatSchedulePreviewCommentary implements SchedulePreviewCommentary {
  private final ChatClient chatClient;

  @Override
  public Flux<String> explainCampaigns(Preview preview) {
    long matched = count(preview, MatchStatus.MATCHED);
    long ambiguous = count(preview, MatchStatus.AMBIGUOUS);
    long missing = count(preview, MatchStatus.NOT_FOUND);
    return stream(
        "Tên đã đối chiếu: %d. Khớp duy nhất: %d. Trùng tên: %d. Không tìm thấy: %d."
            .formatted(preview.campaigns().size(), matched, ambiguous, missing));
  }

  @Override
  public Flux<String> explainWindow(Preview preview) {
    return stream(
        "Mốc bắt đầu UTC: %s. Mốc kết thúc UTC: %s. Cần làm rõ thông tin: %s."
            .formatted(
                describe(preview.startAt()),
                describe(preview.endAt()),
                preview.needsClarification() ? "có" : "không"));
  }

  private Flux<String> stream(String facts) {
    // Chỉ gửi kết quả đã lọc của bước xem trước cho model để diễn giải.
    return Flux.defer(
            () ->
                chatClient
                    .prompt()
                    .system(
                        "Viết một câu ngắn bằng tiếng Việt cho người đang xem trước lịch AdSync. "
                            + "Chỉ diễn giải dữ liệu được cung cấp. Nhắc người dùng kiểm tra phần còn thiếu. "
                            + "Kết quả này là bản xem trước. Dùng văn bản thuần.")
                    .user(facts)
                    .options(ChatOptions.builder().maxTokens(100))
                    .stream()
                    .content())
        .onErrorMap(error -> new AppException(ErrorCode.AI_PROVIDER_UNAVAILABLE, error));
  }

  private static long count(Preview preview, MatchStatus status) {
    return preview.campaigns().stream().filter(match -> match.status() == status).count();
  }

  private static String describe(Instant bound) {
    return bound == null ? "chưa có" : bound.toString();
  }
}
