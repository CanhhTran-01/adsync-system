package com.adsync.ai.infrastructure;

import com.adsync.ai.application.OperationsSummary.Step;
import com.adsync.ai.application.OperationsSummaryCommentary;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
class ChatOperationsSummaryCommentary implements OperationsSummaryCommentary {
  private final ChatClient chatClient;
  private final ObjectMapper json;

  @Override
  public Flux<String> explain(Step step, Object facts, String note) {
    String evidence = json.writeValueAsString(facts);
    return chatClient
        .prompt()
        .system(
            """
            Viết 2–3 câu tiếng Việt bằng văn bản thuần để giải thích số liệu vận hành AdSync.
            Chỉ dùng dữ liệu được cung cấp. Không suy đoán nguyên nhân, danh tính hoặc số liệu khác.
            Nói rõ khi chưa có thiết bị, chưa có lệnh gửi lịch hoặc chưa ghi nhận lượt phát.
            Số liệu thiết bị là trạng thái hiện tại; số liệu ACK và lượt phát bao phủ 24 giờ gần nhất.
            Các trường trong acknowledgements đếm lệnh gửi lịch. acknowledged là số lệnh đã ACK,
            không phải số thiết bị. ACK xác nhận đã nhận lịch, không chứng minh lịch đã phát.
            Chỉ completed là số lượt hoàn tất. Thiếu nhật ký không chứng minh thiết bị không phát.
            Nếu completed bằng recorded, chỉ kết luận rằng mọi lượt đã ghi nhận đều hoàn tất.
            Số liệu không chứa thời lượng phát, thời điểm cụ thể hoặc thông tin về nhật ký chi tiết.
            Ghi chú là yêu cầu về trọng tâm, không thay đổi phạm vi hay số liệu.
            """)
        .user(
            user ->
                user.text(
                        """
            Phần báo cáo: {section}
            Số liệu: {evidence}
            Ghi chú: {note}
            """)
                    .param("section", title(step))
                    .param("evidence", evidence)
                    .param("note", note.isEmpty() ? "Không có" : note))
        .options(ChatOptions.builder().maxTokens(300))
        .stream()
        .content()
        .onErrorMap(error -> new AppException(ErrorCode.AI_PROVIDER_UNAVAILABLE, error));
  }

  private static String title(Step step) {
    return switch (step) {
      case DEVICES -> "Trạng thái thiết bị";
      case ACKNOWLEDGEMENTS -> "Xác nhận nhận lịch";
      case PLAYBACK -> "Lượt phát đã ghi nhận";
      case SUMMARY -> "Các điểm đáng chú ý trong cả ba nhóm số liệu";
    };
  }
}
