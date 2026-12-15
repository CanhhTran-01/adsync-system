package com.adsync.scheduling.application;

import com.adsync.campaign.application.CampaignService;
import com.adsync.campaign.domain.Campaign;
import com.adsync.content.application.PlaylistService;
import com.adsync.content.domain.Playlist.PlaybackItem;
import com.adsync.device.application.DeviceService;
import com.adsync.identity.application.CurrentUser;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ScheduleInputService {
  private final CampaignService campaigns;
  private final DeviceService devices;
  private final PlaylistService playlists;

  public Input load(CurrentUser user, UUID campaignId) {
    // Kiểm tra quyền với campaign và thiết bị đích trước khi lấy dữ liệu playlist.
    var detail = campaigns.get(user, campaignId);
    devices.requireAssignments(user, detail.deviceIds());

    Campaign campaign = detail.campaign();
    List<PlaybackItem> items = playlists.getReadyItems(campaign.details().playlistId());
    return new Input(campaign, detail.deviceIds(), items);
  }

  public record Input(Campaign campaign, List<UUID> deviceIds, List<PlaybackItem> items) {
    public Input {
      deviceIds = List.copyOf(deviceIds);
      items = List.copyOf(items);
    }
  }
}
