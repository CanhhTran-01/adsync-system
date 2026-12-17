package com.adsync.device.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DeviceScheduleEvidence {
  private final Plans plans;

  public List<DevicePlan> countCampaignPlan(
      CurrentUser user, UUID campaignId, Instant from, Instant to) {
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
    return plans.countForOperator(user.id(), campaignId, from, to);
  }

  public interface Plans {
    List<DevicePlan> countForOperator(UUID operatorId, UUID campaignId, Instant from, Instant to);
  }

  public record DevicePlan(UUID deviceId, String deviceName, long planned, Instant evidenceFrom) {}
}
