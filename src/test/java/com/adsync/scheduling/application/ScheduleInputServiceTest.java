package com.adsync.scheduling.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.campaign.application.CampaignService;
import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Detail;
import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.PlaylistService;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.content.domain.Playlist.Item;
import com.adsync.content.domain.Playlist.PlaybackItem;
import com.adsync.device.application.DeviceService;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ScheduleInputServiceTest {
  private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
  private final CampaignService campaigns = mock(CampaignService.class);
  private final DeviceService devices = mock(DeviceService.class);
  private final PlaylistService playlists = mock(PlaylistService.class);
  private final ScheduleInputService service =
      new ScheduleInputService(campaigns, devices, playlists);
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "Operator", Role.USER);
  private final UUID playlistId = UUID.randomUUID();
  private final Campaign campaign =
      new Campaign(
          UUID.randomUUID(),
          user.id(),
          new Details(playlistId, "Demo", null, START, START.plusSeconds(3600), 2, 5L),
          Campaign.Status.DRAFT,
          START,
          START);
  private final List<UUID> deviceIds = List.of(UUID.randomUUID(), UUID.randomUUID());

  @Test
  void loadsAnOwnedCampaignWithItsVerifiedTargetsAndPlaylistItems() {
    var item = new Item(UUID.randomUUID(), UUID.randomUUID(), "clip.mp4", Type.VIDEO, 1, START);
    var playbackItem = new PlaybackItem(item, 30);
    when(campaigns.get(user, campaign.id())).thenReturn(new Detail(campaign, deviceIds));
    when(playlists.getReadyItems(playlistId)).thenReturn(List.of(playbackItem));

    var input = service.load(user, campaign.id());

    assertThat(input.campaign()).isEqualTo(campaign);
    assertThat(input.deviceIds()).containsExactlyElementsOf(deviceIds);
    assertThat(input.items()).containsExactly(playbackItem);
    var calls = inOrder(campaigns, devices, playlists);
    calls.verify(campaigns).get(user, campaign.id());
    calls.verify(devices).requireAssignments(user, deviceIds);
    calls.verify(playlists).getReadyItems(playlistId);
  }

  @Test
  void stopsWhenTheCampaignIsNotAccessibleToTheUser() {
    var error = new AppException(ErrorCode.CAMPAIGN_NOT_FOUND);
    when(campaigns.get(user, campaign.id())).thenThrow(error);

    assertThatThrownBy(() -> service.load(user, campaign.id())).isSameAs(error);
    verifyNoInteractions(devices, playlists);
  }

  @Test
  void stopsWhenATargetDeviceIsNoLongerAssignedToTheUser() {
    var error = new AppException(ErrorCode.DEVICE_NOT_FOUND);
    when(campaigns.get(user, campaign.id())).thenReturn(new Detail(campaign, deviceIds));
    doThrow(error).when(devices).requireAssignments(user, deviceIds);

    assertThatThrownBy(() -> service.load(user, campaign.id())).isSameAs(error);
    verifyNoInteractions(playlists);
  }
}
