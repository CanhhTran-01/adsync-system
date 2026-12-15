package com.adsync.campaign.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.campaign.domain.Campaign.Status;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.PlaylistService;
import com.adsync.device.application.DeviceService;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CampaignServiceTest {
  private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
  private static final Instant END = START.plusSeconds(3600);

  private final UUID playlistId = UUID.randomUUID();
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "Operator", Role.USER);
  private final PlaylistService playlists = mock(PlaylistService.class);
  private final Campaigns campaigns = mock(Campaigns.class);
  private final DeviceService devices = mock(DeviceService.class);
  private final CampaignService service = new CampaignService(campaigns, playlists, devices);

  @Test
  void createsDraftOwnedByTheSignedInUserWithNormalizedTimes() {
    var details = new Details(playlistId, " Lobby ads ", "Demo", START.plusNanos(100), END, 3, 25L);

    var campaign = service.create(user, details);

    assertThat(campaign.id()).isNotNull();
    assertThat(campaign.ownerUserId()).isEqualTo(user.id());
    assertThat(campaign.status()).isEqualTo(Status.DRAFT);
    assertThat(campaign.details())
        .isEqualTo(new Details(playlistId, "Lobby ads", "Demo", START, END, 3, 25L));
    assertThat(campaign.createdAt()).isNotNull().isEqualTo(campaign.updatedAt());
    verify(playlists).requireExists(playlistId);
    verify(campaigns).create(campaign);
  }

  @ParameterizedTest
  @ValueSource(longs = {-1000, 0, 999})
  void rejectsWindowsThatDoNotAdvanceAtDatabasePrecision(long endOffsetNanos) {
    var details =
        new Details(playlistId, "Lobby ads", null, START, START.plusNanos(endOffsetNanos), 0, null);

    assertThatThrownBy(() -> service.create(user, details))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_CAMPAIGN_WINDOW));
    verifyNoInteractions(playlists, campaigns);
  }

  @Test
  void rejectsNegativeTargetPlayCountBeforeSaving() {
    var details = new Details(playlistId, "Lobby ads", null, START, END, 0, -1L);

    assertThatThrownBy(() -> service.create(user, details))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    verifyNoInteractions(playlists, campaigns);
  }

  @Test
  void rejectsUnknownPlaylistWithoutSaving() {
    var details = new Details(playlistId, "Lobby ads", null, START, END, 0, null);
    doThrow(new AppException(ErrorCode.PLAYLIST_NOT_FOUND))
        .when(playlists)
        .requireExists(playlistId);

    assertThatThrownBy(() -> service.create(user, details))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
    verifyNoInteractions(campaigns);
  }

  @Test
  void onlyUserAccountsCanCreateCampaigns() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);
    var details = new Details(playlistId, "Lobby ads", null, START, END, 0, null);

    assertThatThrownBy(() -> service.create(admin, details))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(playlists, campaigns);
  }

  @Test
  void replacesTargetsAfterLockingTheCampaignAndValidatingDistinctDevices() {
    UUID campaignId = UUID.randomUUID();
    UUID firstDevice = UUID.randomUUID();
    UUID secondDevice = UUID.randomUUID();
    var distinctIds = List.of(firstDevice, secondDevice);
    when(campaigns.lockOwned(campaignId, user.id())).thenReturn(true);

    assertThat(
            service.replaceDevices(
                user, campaignId, List.of(firstDevice, secondDevice, firstDevice)))
        .isEqualTo(distinctIds);

    var calls = inOrder(campaigns, devices);
    calls.verify(campaigns).lockOwned(campaignId, user.id());
    calls.verify(devices).requireApprovedAssignments(user, distinctIds);
    calls.verify(campaigns).replaceDevices(eq(campaignId), eq(distinctIds), any(Instant.class));
  }

  @Test
  void anEmptyDeviceListClearsTheCampaignTargets() {
    UUID campaignId = UUID.randomUUID();
    when(campaigns.lockOwned(campaignId, user.id())).thenReturn(true);

    assertThat(service.replaceDevices(user, campaignId, List.of())).isEmpty();

    verify(campaigns).replaceDevices(eq(campaignId), eq(List.of()), any(Instant.class));
  }

  @Test
  void hidesCampaignsOutsideTheCurrentUsersOwnership() {
    UUID campaignId = UUID.randomUUID();

    assertThatThrownBy(() -> service.replaceDevices(user, campaignId, List.of(UUID.randomUUID())))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NOT_FOUND));
    verifyNoInteractions(devices);
    verify(campaigns, never()).replaceDevices(any(), any(), any());
  }

  @Test
  void keepsTheCurrentTargetsWhenAnyDeviceIsIneligible() {
    UUID campaignId = UUID.randomUUID();
    var ids = List.of(UUID.randomUUID(), UUID.randomUUID());
    when(campaigns.lockOwned(campaignId, user.id())).thenReturn(true);
    doThrow(new AppException(ErrorCode.DEVICE_NOT_APPROVED))
        .when(devices)
        .requireApprovedAssignments(user, ids);

    assertThatThrownBy(() -> service.replaceDevices(user, campaignId, ids))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_APPROVED));
    verify(campaigns, never()).replaceDevices(any(), any(), any());
  }
}
