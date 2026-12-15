package com.adsync.campaign.api;

import com.adsync.campaign.domain.Campaign.Changes;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

class UpdateCampaignRequest {
  @JsonSetter(nulls = Nulls.FAIL)
  private UUID playlistId;

  @JsonSetter(nulls = Nulls.FAIL)
  @Size(max = 255)
  private String name;

  @JsonSetter(nulls = Nulls.FAIL)
  private Instant startAt;

  @JsonSetter(nulls = Nulls.FAIL)
  private Instant endAt;

  @JsonSetter(nulls = Nulls.FAIL)
  private Integer priority;

  private String description;
  private boolean descriptionProvided;

  @PositiveOrZero private Long targetPlayCount;
  private boolean targetPlayCountProvided;

  // Ghi nhận trường tùy chọn có mặt để phân biệt thiếu trường với yêu cầu xóa giá trị.
  @JsonSetter
  void setDescription(String description) {
    this.description = description;
    descriptionProvided = true;
  }

  @JsonSetter
  void setTargetPlayCount(Long targetPlayCount) {
    this.targetPlayCount = targetPlayCount;
    targetPlayCountProvided = true;
  }

  Changes toChanges() {
    return new Changes(
        playlistId,
        name,
        description,
        descriptionProvided,
        startAt,
        endAt,
        priority,
        targetPlayCount,
        targetPlayCountProvided);
  }
}
