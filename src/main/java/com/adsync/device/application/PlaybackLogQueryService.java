package com.adsync.device.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.domain.PlaybackEvent.Filter;
import com.adsync.device.domain.PlaybackEvent.Log;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PlaybackLogQueryService {
  private final PlaybackLogs logs;

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Page<Log> list(CurrentUser user, Filter filter, Pageable page) {
    if (filter.from() != null && filter.to() != null && !filter.to().isAfter(filter.from())) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }

    // Đọc trang và tổng số từ cùng một snapshot, kể cả khi thiết bị đang gửi nhật ký.
    // tránh sai lệch trong cùng 1 response.
    return switch (user.role()) {
      case ADMIN -> logs.findAll(filter, page);
      case USER -> logs.findForOperator(user.id(), filter, page);
    };
  }

  public List<CompletedByDevice> countCompletedByCampaignAndDevice(
      CurrentUser user,
      UUID campaignId,
      Instant from,
      Instant to,
      Instant goalFrom,
      Instant goalTo) {
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
    if (!to.isAfter(from)) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    // Tính số lượt trong kỳ và số lượt tính vào mục tiêu từ cùng tập nhật ký đã phân quyền.
    return logs.countCompletedForCampaign(user.id(), campaignId, from, to, goalFrom, goalTo);
  }

  public record CompletedByDevice(
      UUID deviceId, String deviceName, long inPeriod, long towardTarget) {}
}
