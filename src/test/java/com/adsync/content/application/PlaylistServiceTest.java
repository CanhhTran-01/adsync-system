package com.adsync.content.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Metadata;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.content.domain.Playlist;
import com.adsync.content.domain.Playlist.Detail;
import com.adsync.content.domain.Playlist.Item;
import com.adsync.content.domain.Playlist.MetadataChanges;
import com.adsync.content.domain.Playlist.PlaybackItem;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PlaylistServiceTest {
  private static final Instant CREATED_AT = Instant.parse("2026-12-13T12:00:00Z");

  private final Playlists playlists = mock(Playlists.class);
  private final MediaAssets mediaAssets = mock(MediaAssets.class);
  private final PlaylistService service = new PlaylistService(playlists, mediaAssets);
  private final UUID creator = UUID.randomUUID();
  private final Playlist playlist =
      new Playlist(UUID.randomUUID(), "Demo", null, creator, CREATED_AT, CREATED_AT);
  private final UUID mediaId = UUID.randomUUID();
  private final Item first = item(1);
  private final Item second = item(2);
  private final Item third = item(3);

  @Test
  void createsAnEmptyPlaylistForTheCurrentUser() {
    Playlist created = service.create(" Demo ", "Evening slot", creator);

    assertThat(created.name()).isEqualTo("Demo");
    assertThat(created.description()).isEqualTo("Evening slot");
    assertThat(created.createdBy()).isEqualTo(creator);
    assertThat(created.createdAt()).isEqualTo(created.updatedAt());
    verify(playlists).create(created);
  }

  @Test
  void updatesOnlySuppliedMetadataAndKeepsTheOwnerAndCreationTime() {
    var current = new Playlist(playlist.id(), "Demo", "Original", creator, CREATED_AT, CREATED_AT);
    when(playlists.findOwnedForUpdate(playlist.id(), creator)).thenReturn(Optional.of(current));

    Playlist renamed =
        service.updateMetadata(
            playlist.id(), new MetadataChanges(" New name ", null, false), creator);
    assertThat(renamed.name()).isEqualTo("New name");
    assertThat(renamed.description()).isEqualTo("Original");
    assertThat(renamed.createdBy()).isEqualTo(creator);
    assertThat(renamed.createdAt()).isEqualTo(CREATED_AT);
    assertThat(renamed.updatedAt()).isAfter(CREATED_AT);
    verify(playlists).updateMetadata(renamed);

    when(playlists.findOwnedForUpdate(playlist.id(), creator)).thenReturn(Optional.of(renamed));
    Playlist cleared =
        service.updateMetadata(playlist.id(), new MetadataChanges(null, null, true), creator);
    assertThat(cleared.name()).isEqualTo("New name");
    assertThat(cleared.description()).isNull();
    verify(playlists).updateMetadata(cleared);
    verify(playlists, never()).updateItems(any());
  }

  @Test
  void rejectsABlankNameAndKeepsTheTimestampOnANoOp() {
    when(playlists.findOwnedForUpdate(playlist.id(), creator)).thenReturn(Optional.of(playlist));
    assertThat(
            service.updateMetadata(
                playlist.id(), new MetadataChanges(" Demo ", null, false), creator))
        .isEqualTo(playlist);
    assertThatThrownBy(
            () ->
                service.updateMetadata(
                    playlist.id(), new MetadataChanges("  ", null, false), creator))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    verify(playlists, never()).updateMetadata(any());
  }

  @Test
  void hidesUnknownAndUnownedPlaylistsOnUpdateAndDelete() {
    UUID otherUser = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                service.updateMetadata(
                    playlist.id(), new MetadataChanges("New name", null, false), otherUser))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
    assertThatThrownBy(() -> service.delete(playlist.id(), otherUser))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
    verify(playlists, never()).updateMetadata(any());

    when(playlists.deleteOwned(playlist.id(), creator)).thenReturn(true);
    service.delete(playlist.id(), creator);
    verify(playlists).deleteOwned(playlist.id(), creator);
  }

  @Test
  void returnsNotFoundForAnUnknownPlaylist() {
    assertThatThrownBy(() -> service.getOwned(playlist.id(), creator))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  @Test
  void loadsPlaybackItemsInPlaylistOrderWithDuplicatesAndStoredDurations() {
    UUID videoId = UUID.randomUUID();
    var video = new Item(UUID.randomUUID(), videoId, "clip.mp4", Type.VIDEO, 2, CREATED_AT);
    givenPlaybackItems(first, video, third);
    when(mediaAssets.findAllById(List.of(mediaId, videoId)))
        .thenReturn(
            List.of(
                media(videoId, "clip.mp4", MediaFormat.MP4, Status.READY, 30),
                media(Status.READY)));

    assertThat(service.getReadyItems(playlist.id()))
        .containsExactly(
            new PlaybackItem(first, null),
            new PlaybackItem(video, 30),
            new PlaybackItem(third, null));
  }

  @Test
  void returnsAnEmptyListForAnEmptyPlaylistWithoutLoadingMedia() {
    givenPlaybackItems();

    assertThat(service.getReadyItems(playlist.id())).isEmpty();
    verifyNoInteractions(mediaAssets);
  }

  @Test
  void rejectsPlaybackItemsWhenPlaylistContainsNonReadyMedia() {
    givenPlaybackItems(first);
    when(mediaAssets.findAllById(List.of(mediaId))).thenReturn(List.of(media(Status.PROCESSING)));

    assertThatThrownBy(() -> service.getReadyItems(playlist.id()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.MEDIA_NOT_READY));
  }

  @Test
  void rejectsPlaybackItemsWhenMediaIsMissing() {
    givenPlaybackItems(first);
    when(mediaAssets.findAllById(List.of(mediaId))).thenReturn(List.of());

    assertThatThrownBy(() -> service.getReadyItems(playlist.id()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.MEDIA_NOT_FOUND));
  }

  @Test
  void canCheckPlaylistExistenceWithoutLoadingItsItems() {
    when(playlists.findById(playlist.id())).thenReturn(Optional.of(playlist));

    service.requireOwned(playlist.id(), creator);

    verify(playlists, never()).findDetail(any());
  }

  @Test
  void requiresAPlaylistOwnedByTheUser() {
    when(playlists.findById(playlist.id())).thenReturn(Optional.of(playlist));

    assertThatThrownBy(() -> service.requireOwned(playlist.id(), UUID.randomUUID()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  @Test
  void hidesPlaylistDetailsFromAnotherUser() {
    givenPlaybackItems(first);

    assertThatThrownBy(() -> service.getOwned(playlist.id(), UUID.randomUUID()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
  }

  @Test
  void cannotAppendReorderOrRemoveOnAnotherUsersPlaylist() {
    givenItems(first);
    UUID otherUser = UUID.randomUUID();

    assertThatThrownBy(() -> service.append(playlist.id(), mediaId, otherUser))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PLAYLIST_NOT_FOUND));
    assertThatThrownBy(() -> service.reorder(playlist.id(), List.of(first.id()), otherUser))
        .isInstanceOf(AppException.class);
    assertThatThrownBy(() -> service.remove(playlist.id(), first.id(), otherUser))
        .isInstanceOf(AppException.class);
    verifyNoInteractions(mediaAssets);
    verify(playlists, never()).updateItems(any());
  }

  @Test
  void appendsReadyMediaUsingASeparateItemIdForTheSameMedia() {
    givenItems(first);
    when(mediaAssets.findByIdAndCreatedBy(mediaId, creator))
        .thenReturn(Optional.of(media(Status.READY)));

    Item added = service.append(playlist.id(), mediaId, creator);

    assertThat(added.id()).isNotEqualTo(first.id());
    assertThat(added.mediaId()).isEqualTo(first.mediaId());
    assertThat(added.position()).isEqualTo(2);
    assertThat(savedDetail().items()).containsExactly(first, added);
  }

  @Test
  void rejectsNonReadyMediaWithoutChangingThePlaylist() {
    givenItems(first);
    when(mediaAssets.findByIdAndCreatedBy(mediaId, creator))
        .thenReturn(Optional.of(media(Status.PROCESSING)));

    assertThatThrownBy(() -> service.append(playlist.id(), mediaId, creator))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.MEDIA_NOT_READY));
    verify(playlists, never()).updateItems(any());
  }

  @Test
  void rejectsAnotherUsersMediaWithoutChangingThePlaylist() {
    givenItems(first);
    when(mediaAssets.findById(mediaId)).thenReturn(Optional.of(media(Status.READY)));

    assertThatThrownBy(() -> service.append(playlist.id(), mediaId, creator))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.MEDIA_NOT_FOUND));
    verify(playlists, never()).updateItems(any());
  }

  @Test
  void reordersItemsThatReferToTheSameMedia() {
    givenItems(first, second);

    Detail reordered = service.reorder(playlist.id(), List.of(second.id(), first.id()), creator);

    assertThat(reordered.items()).extracting(Item::id).containsExactly(second.id(), first.id());
    assertThat(reordered.items()).extracting(Item::position).containsExactly(1, 2);
    verify(playlists).updateItems(reordered);
  }

  @Test
  void rejectsIncompleteDuplicateOrForeignItemIds() {
    givenItems(first, second);

    assertInvalidOrder(List.of(first.id()));
    assertInvalidOrder(List.of(first.id(), first.id()));
    assertInvalidOrder(List.of(first.id(), UUID.randomUUID()));
    verify(playlists, never()).updateItems(any());
  }

  @Test
  void leavesPlaylistUnchangedWhenRequestedOrderMatchesCurrentOrder() {
    Detail current = givenItems(first, second);

    assertThat(service.reorder(playlist.id(), List.of(first.id(), second.id()), creator))
        .isEqualTo(current);
    verify(playlists, never()).updateItems(any());
  }

  @Test
  void removesAnItemAndClosesTheGapInPositions() {
    givenItems(first, second, third);

    service.remove(playlist.id(), second.id(), creator);

    List<Item> remaining = savedDetail().items();
    assertThat(remaining).extracting(Item::id).containsExactly(first.id(), third.id());
    assertThat(remaining).extracting(Item::position).containsExactly(1, 2);
  }

  @Test
  void cannotRemoveAnItemOutsideThePlaylist() {
    givenItems(first);

    assertThatThrownBy(() -> service.remove(playlist.id(), second.id(), creator))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.PLAYLIST_ITEM_NOT_FOUND));
    verify(playlists, never()).updateItems(any());
  }

  private Detail givenItems(Item... items) {
    var detail = new Detail(playlist, List.of(items));
    when(playlists.findOwnedDetailForUpdate(playlist.id(), creator))
        .thenReturn(Optional.of(detail));
    return detail;
  }

  private void givenPlaybackItems(Item... items) {
    when(playlists.findDetail(playlist.id()))
        .thenReturn(Optional.of(new Detail(playlist, List.of(items))));
  }

  private Detail savedDetail() {
    var saved = ArgumentCaptor.forClass(Detail.class);
    verify(playlists).updateItems(saved.capture());
    return saved.getValue();
  }

  private void assertInvalidOrder(List<UUID> itemIds) {
    assertThatThrownBy(() -> service.reorder(playlist.id(), itemIds, creator))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_PLAYLIST_ORDER));
  }

  private Item item(int position) {
    return new Item(UUID.randomUUID(), mediaId, "banner.png", Type.IMAGE, position, CREATED_AT);
  }

  private MediaAsset media(Status status) {
    return media(mediaId, "banner.png", MediaFormat.PNG, status, null);
  }

  private MediaAsset media(
      UUID id, String name, MediaFormat format, Status status, Integer durationSeconds) {
    return new MediaAsset(
        id,
        name,
        format,
        1024,
        "a".repeat(64),
        "originals/" + name,
        null,
        status,
        new Metadata(durationSeconds, 640, 360),
        creator,
        CREATED_AT,
        CREATED_AT);
  }
}
