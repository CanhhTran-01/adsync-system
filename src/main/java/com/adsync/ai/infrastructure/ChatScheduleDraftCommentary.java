package com.adsync.ai.infrastructure;

import com.adsync.ai.application.AiScheduleDraftExplanationService.Facts;
import com.adsync.ai.application.ScheduleDraftCommentary;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

@Component
@RequiredArgsConstructor
class ChatScheduleDraftCommentary implements ScheduleDraftCommentary {
  private final ChatClient chatClient;

  @Override
  public Flux<String> explain(Facts facts) {
    var details =
        """
        Phiên bản lịch: %d
        Lượt đã xếp: %d
        Số chiến dịch có lịch phát: %d
        Số thiết bị có lịch phát: %d
        Lượt đầu bắt đầu (UTC): %s
        Lượt cuối kết thúc (UTC): %s
        Điểm Timefold: %s
        """
            .formatted(
                facts.versionNumber(),
                facts.scheduledEntries(),
                facts.scheduledCampaigns(),
                facts.scheduledDevices(),
                Objects.toString(facts.firstStartAt(), "không có"),
                Objects.toString(facts.lastEndAt(), "không có"),
                Objects.toString(facts.solverScore(), "không có"));
    return Flux.defer(
            () ->
                chatClient
                    .prompt()
                    .system(
                        """
                        Viết 2–3 câu tiếng Việt, văn bản thuần, giải thích kết quả xếp lịch AdSync.
                        Chỉ dùng số liệu được cung cấp. Đây là lượt dự kiến, chưa phải lượt đã phát.
                        Nếu số lượt đã xếp bằng 0, nói rõ lịch chưa có lượt phát.
                        Nếu nhắc giờ, giữ múi giờ UTC. Nếu nhắc điểm Timefold, giữ nguyên giá trị.
                        Không suy đoán lý do bỏ lượt, mục tiêu chiến dịch hoặc trạng thái duyệt và gửi lịch.
                        """)
                    .user(details)
                    .options(ChatOptions.builder().maxTokens(220))
                    .stream()
                    .content())
        .onErrorMap(error -> new AppException(ErrorCode.AI_PROVIDER_UNAVAILABLE, error));
  }
}
