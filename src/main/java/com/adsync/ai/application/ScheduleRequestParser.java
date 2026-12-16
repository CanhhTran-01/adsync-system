package com.adsync.ai.application;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;

public interface ScheduleRequestParser {
  Interpretation parse(String request, ZonedDateTime referenceTime);

  // Tên và mốc giờ là đề xuất để đối chiếu. Giá trị null biểu thị mốc cần làm rõ.
  record Interpretation(List<String> campaignNames, Instant startAt, Instant endAt) {
    public Interpretation {
      campaignNames = List.copyOf(campaignNames);
    }
  }
}
