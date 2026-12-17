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

import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Changes;
import com.adsync.campaign.domain.Campaign.Detail;
import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.campaign.domain.Campaign.NameMatch;
import com.adsync.campaign.domain.Campaign.NameMatch.Candidate;
import com.adsync.campaign.domain.Campaign.NameMatch.MatchStatus;
import com.adsync.campaign.domain.Campaign.Status;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.PlaylistService;
import com.adsync.device.application.DeviceService;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

class CampaignServiceTest {
  private static final Instant START = Instant.parse("2026-12-16T10:00:00Z");
  private static final Instant END = START.plusSeconds(3600);

  private final UUID playlistId = UUID.randomUUID();
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "Operator", Role.USER);
  private final PlaylistService playlists = mock(PlaylistService.class);
  private final Campaigns campaigns = mock(Campaigns.class);
  private final DeviceService devices = mock(DeviceService.class);
  private final CampaignScheduleCleanup scheduleCleanup = mock(CampaignScheduleCleanup.class);
  private final CampaignService service =
      new CampaignService(campaigns, playlists, devices, scheduleCleanup);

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
    verify(playlists).requireOwned(playlistId, user.id());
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
        .requireOwned(playlistId, user.id());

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
  void listsCampaignsUsingTheAuthenticatedUsersId() {
    var page = PageRequest.of(0, 20);
    var results = Page.<Campaign>empty(page);
    when(campaigns.listForOwner(user.id(), page)).thenReturn(results);

    assertThat(service.list(user, page)).isSameAs(results);

    verify(campaigns).listForOwner(user.id(), page);
  }

  @Test
  void adminCannotListCampaigns() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);
    var page = PageRequest.of(0, 20);

    assertThatThrownBy(() -> service.list(admin, page))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(campaigns);
  }

  @Test
  void matchesOwnedNamesInRequestOrderAndKeepsAmbiguousCandidates() {
    var firstSummer = new Candidate(UUID.randomUUID(), "Mùa Hè", START, END);
    var secondSummer = new Candidate(UUID.randomUUID(), "MÙA HÈ", END, END.plusSeconds(3600));
    var tet = new Candidate(UUID.randomUUID(), "Tết Vui", START, END);
    var lookupNames = List.of("mùa hè", "tết vui", "tet vui");
    when(campaigns.findByNormalizedNamesForOwner(user.id(), lookupNames))
        .thenReturn(List.of(tet, firstSummer, secondSummer));

    var matches =
        service.matchOwnedNames(user, List.of(" Mùa Hè ", "TẾT VUI", "mùa hè", "Tet Vui"));

    assertThat(matches)
        .containsExactly(
            new NameMatch("Mùa Hè", List.of(firstSummer, secondSummer)),
            new NameMatch("TẾT VUI", List.of(tet)),
            new NameMatch("Tet Vui", List.of()))
        .extracting(NameMatch::status)
        .containsExactly(MatchStatus.AMBIGUOUS, MatchStatus.MATCHED, MatchStatus.NOT_FOUND);
    verify(campaigns).findByNormalizedNamesForOwner(user.id(), lookupNames);
  }

  @Test
  void skipsCampaignLookupWhenThereAreNoNames() {
    assertThat(service.matchOwnedNames(user, List.of(" "))).isEmpty();
    verifyNoInteractions(campaigns);
  }

  @Test
  void adminCannotMatchCampaignNames() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);

    assertThatThrownBy(() -> service.matchOwnedNames(admin, List.of("Tết Vui")))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(campaigns);
  }

  @Test
  void getsCampaignAndTargetsUsingTheAuthenticatedUsersId() {
    UUID campaignId = UUID.randomUUID();
    var details = new Details(playlistId, "Lobby ads", null, START, END, 0, null);
    var campaign = new Campaign(campaignId, user.id(), details, Status.DRAFT, START, START);
    var detail = new Detail(campaign, List.of(UUID.randomUUID()));
    when(campaigns.findDetailForOwner(campaignId, user.id())).thenReturn(Optional.of(detail));

    assertThat(service.get(user, campaignId)).isEqualTo(detail);
    verify(campaigns).findDetailForOwner(campaignId, user.id());
  }

  @Test
  void returnsNotFoundWhenNoCampaignMatchesTheOwnerAndId() {
    UUID campaignId = UUID.randomUUID();
    when(campaigns.findDetailForOwner(campaignId, user.id())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.get(user, campaignId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NOT_FOUND));
  }

  @Test
  void adminCannotReadCampaignDetails() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);

    assertThatThrownBy(() -> service.get(admin, UUID.randomUUID()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(campaigns);
  }

  @Test
  void updatesOnlySuppliedFieldsAndKeepsCampaignIdentity() {
    UUID campaignId = UUID.randomUUID();
    var current = lockedCampaign(campaignId);
    var changes = new Changes(null, " New name ", null, false, null, null, null, null, false);

    var updated = service.update(user, campaignId, changes);

    assertThat(updated.details())
        .isEqualTo(new Details(playlistId, "New name", "Demo", START, END, 3, 25L));
    assertThat(updated.id()).isEqualTo(current.id());
    assertThat(updated.ownerUserId()).isEqualTo(current.ownerUserId());
    assertThat(updated.createdAt()).isEqualTo(current.createdAt());
    assertThat(updated.status()).isEqualTo(current.status());
    assertThat(updated.updatedAt()).isAfter(current.updatedAt());
    verify(campaigns).update(updated);
    verifyNoInteractions(playlists, devices);
  }

  @Test
  void validatesTheNewPlaylistAndClearsExplicitlyNullOptionalFields() {
    UUID campaignId = UUID.randomUUID();
    UUID newPlaylist = UUID.randomUUID();
    lockedCampaign(campaignId);
    var changes = new Changes(newPlaylist, null, null, true, null, null, null, null, true);

    var updated = service.update(user, campaignId, changes);

    assertThat(updated.details())
        .isEqualTo(new Details(newPlaylist, "Lobby ads", null, START, END, 3, null));
    var calls = inOrder(playlists, campaigns);
    calls.verify(playlists).requireOwned(newPlaylist, user.id());
    calls.verify(campaigns).update(updated);
  }

  @Test
  void validatesTheTimeWindowAfterMergingWithTheStoredValues() {
    UUID campaignId = UUID.randomUUID();
    lockedCampaign(campaignId);
    var changes = new Changes(null, null, null, false, END, null, null, null, false);

    assertThatThrownBy(() -> service.update(user, campaignId, changes))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_CAMPAIGN_WINDOW));
    verify(campaigns, never()).update(any());
  }

  @Test
  void rejectsABlankNameWithoutUpdatingTheCampaign() {
    UUID campaignId = UUID.randomUUID();
    lockedCampaign(campaignId);
    var changes = new Changes(null, "  ", null, false, null, null, null, null, false);

    assertThatThrownBy(() -> service.update(user, campaignId, changes))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    verify(campaigns, never()).update(any());
  }

  @Test
  void rejectsAnUnknownPlaylistWithoutUpdatingTheCampaign() {
    UUID campaignId = UUID.randomUUID();
    UUID newPlaylist = UUID.randomUUID();
    lockedCampaign(campaignId);
    var changes = new Changes(newPlaylist, null, null, false, null, null, null, null, false);
    doThrow(new AppException(ErrorCode.PLAYLIST_NOT_FOUND))
        .when(playlists)
        .requireOwned(newPlaylist, user.id());

    assertThatThrownBy(() -> service.update(user, campaignId, changes))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
    verify(campaigns, never()).update(any());
  }

  @Test
  void keepsTheTimestampWhenThePatchMakesNoChanges() {
    UUID campaignId = UUID.randomUUID();
    var current = lockedCampaign(campaignId);
    var changes = new Changes(null, " Lobby ads ", null, false, null, null, null, null, false);

    assertThat(service.update(user, campaignId, changes)).isSameAs(current);

    verify(campaigns, never()).update(any());
  }

  @Test
  void deletesAnOwnedDraftAfterLockingItAndCleaningUpSchedules() {
    UUID campaignId = UUID.randomUUID();
    when(campaigns.findOwnedForDeletion(campaignId, user.id()))
        .thenReturn(Optional.of(campaign(campaignId)));

    service.delete(user, campaignId);

    var calls = inOrder(campaigns, scheduleCleanup);
    calls.verify(campaigns).findOwnedForDeletion(campaignId, user.id());
    calls.verify(scheduleCleanup).removeDraftReferences(campaignId);
    calls.verify(campaigns).delete(campaignId);
    verifyNoInteractions(playlists, devices);
  }

  @Test
  void keepsTheCampaignWhenScheduleHistoryPreventsDeletion() {
    UUID campaignId = UUID.randomUUID();
    when(campaigns.findOwnedForDeletion(campaignId, user.id()))
        .thenReturn(Optional.of(campaign(campaignId)));
    var conflict = new AppException(ErrorCode.CAMPAIGN_HAS_SCHEDULE_HISTORY);
    doThrow(conflict).when(scheduleCleanup).removeDraftReferences(campaignId);

    assertThatThrownBy(() -> service.delete(user, campaignId)).isSameAs(conflict);
    verify(campaigns, never()).delete(any());
  }

  @Test
  void returnsNotFoundForADeleteOutsideTheUsersOwnership() {
    UUID campaignId = UUID.randomUUID();
    when(campaigns.findOwnedForDeletion(campaignId, user.id())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.delete(user, campaignId))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.CAMPAIGN_NOT_FOUND));
    verify(campaigns, never()).delete(any());
    verifyNoInteractions(scheduleCleanup);
  }

  @Test
  void adminCannotDeleteACampaign() {
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);

    assertThatThrownBy(() -> service.delete(admin, UUID.randomUUID()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(campaigns, scheduleCleanup);
  }

  @Test
  void replacesTargetsAfterLockingTheCampaignAndValidatingDistinctDevices() {
    UUID campaignId = UUID.randomUUID();
    UUID firstDevice = UUID.randomUUID();
    UUID secondDevice = UUID.randomUUID();
    var distinctIds = List.of(firstDevice, secondDevice);
    lockedCampaign(campaignId);

    assertThat(
            service.replaceDevices(
                user, campaignId, List.of(firstDevice, secondDevice, firstDevice)))
        .isEqualTo(distinctIds);

    var calls = inOrder(campaigns, devices);
    calls.verify(campaigns).findOwnedForUpdate(campaignId, user.id());
    distinctIds.stream()
        .sorted()
        .forEach(id -> calls.verify(devices).requireAssignmentForUpdate(user, id));
    calls.verify(campaigns).replaceDevices(eq(campaignId), eq(distinctIds), any(Instant.class));
  }

  @Test
  void anEmptyDeviceListClearsTheCampaignTargets() {
    UUID campaignId = UUID.randomUUID();
    lockedCampaign(campaignId);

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
    lockedCampaign(campaignId);
    doThrow(new AppException(ErrorCode.DEVICE_NOT_FOUND))
        .when(devices)
        .requireAssignmentForUpdate(user, ids.getLast());

    assertThatThrownBy(() -> service.replaceDevices(user, campaignId, ids))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
    verify(campaigns, never()).replaceDevices(any(), any(), any());
  }

  private Campaign lockedCampaign(UUID campaignId) {
    var campaign = campaign(campaignId);
    when(campaigns.findOwnedForUpdate(campaignId, user.id())).thenReturn(Optional.of(campaign));
    return campaign;
  }

  private Campaign campaign(UUID campaignId) {
    var details = new Details(playlistId, "Lobby ads", "Demo", START, END, 3, 25L);
    return new Campaign(campaignId, user.id(), details, Status.DRAFT, Instant.EPOCH, Instant.EPOCH);
  }
}
