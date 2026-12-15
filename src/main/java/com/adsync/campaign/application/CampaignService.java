package com.adsync.campaign.application;

import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.campaign.domain.Campaign.Status;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.PlaylistService;
import com.adsync.device.application.DeviceService;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CampaignService {
  private final Campaigns campaigns;
  private final PlaylistService playlists;
  private final DeviceService devices;

  @Transactional
  public Campaign create(CurrentUser user, Details details) {
    requireUser(user);
    Details normalized = normalize(details);
    playlists.requireExists(normalized.playlistId());

    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    var campaign = new Campaign(UUID.randomUUID(), user.id(), normalized, Status.DRAFT, now, now);
    campaigns.create(campaign);
    return campaign;
  }

  @Transactional
  public List<UUID> replaceDevices(CurrentUser user, UUID campaignId, List<UUID> deviceIds) {
    requireUser(user);
    if (!campaigns.lockOwned(campaignId, user.id())) {
      throw new AppException(ErrorCode.CAMPAIGN_NOT_FOUND);
    }

    // Kiểm tra quyền với toàn bộ thiết bị trước khi thay danh sách trong cùng giao dịch.
    List<UUID> distinctIds = deviceIds.stream().distinct().toList();
    devices.requireApprovedAssignments(user, distinctIds);
    campaigns.replaceDevices(campaignId, distinctIds, Instant.now().truncatedTo(ChronoUnit.MICROS));
    return distinctIds;
  }

  private static void requireUser(CurrentUser user) {
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
  }

  private static Details normalize(Details details) {
    // Kiểm tra khoảng thời gian theo độ chính xác mà PostgreSQL lưu.
    Instant startAt = details.startAt().truncatedTo(ChronoUnit.MICROS);
    Instant endAt = details.endAt().truncatedTo(ChronoUnit.MICROS);
    if (!endAt.isAfter(startAt)) {
      throw new AppException(ErrorCode.INVALID_CAMPAIGN_WINDOW);
    }
    if (details.targetPlayCount() != null && details.targetPlayCount() < 0) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    return new Details(
        details.playlistId(),
        details.name().strip(),
        details.description(),
        startAt,
        endAt,
        details.priority(),
        details.targetPlayCount());
  }
}
