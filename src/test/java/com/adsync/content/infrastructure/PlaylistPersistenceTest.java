package com.adsync.content.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.assertArg;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.content.domain.Playlist;
import com.adsync.content.domain.Playlist.Detail;
import com.adsync.content.domain.Playlist.Item;
import com.adsync.content.infrastructure.JpaPlaylists.DetailRow;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlaylistPersistenceTest {
  private static final Instant CREATED_AT = Instant.parse("2026-12-13T12:00:00Z");
  private static final String MEDIA_NAME = "banner.png";

  private final JpaPlaylists playlists = mock(JpaPlaylists.class);
  private final JpaPlaylistItems playlistItems = mock(JpaPlaylistItems.class);
  private final PlaylistPersistence persistence = new PlaylistPersistence(playlists, playlistItems);
  private final UUID mediaId = UUID.randomUUID();
  private final Playlist playlist =
      new Playlist(UUID.randomUUID(), "Demo", null, UUID.randomUUID(), CREATED_AT, CREATED_AT);
  private final PlaylistEntity entity = new PlaylistEntity(playlist);

  @Test
  void assemblesOrderedItemsAndMediaMetadataFromDetailRows() {
    Item first = item(1);
    Item second =
        new Item(UUID.randomUUID(), UUID.randomUUID(), "lobby.mp4", Type.VIDEO, 2, CREATED_AT);
    var rows = List.of(row(first), row(second));
    when(playlists.findDetailRows(playlist.id())).thenReturn(rows);

    assertThat(persistence.findDetail(playlist.id()))
        .contains(new Detail(playlist, List.of(first, second)));
  }

  @Test
  void distinguishesAnEmptyPlaylistFromAMissingPlaylist() {
    var empty = new DetailRow(entity, null, null, null);
    when(playlists.findDetailRows(playlist.id())).thenReturn(List.of(empty));

    assertThat(persistence.findDetail(playlist.id())).contains(new Detail(playlist, List.of()));
    assertThat(persistence.findDetail(UUID.randomUUID())).isEmpty();
  }

  @Test
  void locksThePlaylistBeforeLoadingItemsForAnEdit() {
    var row = row(item(1));
    when(playlists.lockOwnedById(playlist.id(), playlist.createdBy()))
        .thenReturn(Optional.of(entity));
    when(playlists.findDetailRows(playlist.id())).thenReturn(List.of(row));

    assertThat(persistence.findOwnedDetailForUpdate(playlist.id(), playlist.createdBy()))
        .isPresent();
    var calls = inOrder(playlists);
    calls.verify(playlists).lockOwnedById(playlist.id(), playlist.createdBy());
    calls.verify(playlists).findDetailRows(playlist.id());
  }

  @Test
  void persistsNewItemsAndDeletesRemovedItemsWithTheChildRepository() {
    Item added = item(2);
    var removed = new PlaylistItemEntity(entity, item(1));
    var retained = new PlaylistItemEntity(entity, item(2));
    var original = new Detail(playlist, List.of(retained.toDomain(MEDIA_NAME, Type.IMAGE)));
    Instant updatedAt = CREATED_AT.plusSeconds(60);
    Detail update = original.withItems(List.of(original.items().getFirst(), added), updatedAt);
    when(playlists.getReferenceById(playlist.id())).thenReturn(entity);
    when(playlistItems.findAllByPlaylist_Id(playlist.id())).thenReturn(List.of(removed, retained));

    persistence.updateItems(update);

    verify(playlistItems)
        .save(
            assertArg(
                saved -> assertThat(saved.toDomain(MEDIA_NAME, Type.IMAGE)).isEqualTo(added)));
    verify(playlistItems)
        .deleteAll(
            assertArg(
                deleted ->
                    assertThat(deleted)
                        .extracting(PlaylistItemEntity::getId)
                        .containsExactly(removed.getId())));
    assertThat(retained.toDomain(MEDIA_NAME, Type.IMAGE)).isEqualTo(update.items().getFirst());
    assertThat(entity.toDomain().updatedAt()).isEqualTo(updatedAt);
  }

  private DetailRow row(Item item) {
    return new DetailRow(
        entity, new PlaylistItemEntity(entity, item), item.originalName(), item.mediaType());
  }

  private Item item(int position) {
    return new Item(UUID.randomUUID(), mediaId, MEDIA_NAME, Type.IMAGE, position, CREATED_AT);
  }
}
