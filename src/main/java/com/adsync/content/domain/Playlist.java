package com.adsync.content.domain;

import com.adsync.content.domain.MediaFormat.Type;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

public record Playlist(
    UUID id,
    String name,
    String description,
    UUID createdBy,
    Instant createdAt,
    Instant updatedAt) {
  public record MetadataChanges(String name, String description, boolean descriptionProvided) {}

  public record Item(
      UUID id, UUID mediaId, String originalName, Type mediaType, int position, Instant createdAt) {
    public static Item fromMedia(UUID id, MediaAsset media, int position, Instant createdAt) {
      return new Item(
          id, media.id(), media.originalName(), media.format().getType(), position, createdAt);
    }

    private Item atPosition(int position) {
      return new Item(id, mediaId, originalName, mediaType, position, createdAt);
    }
  }

  public record PlaybackItem(Item item, Integer durationSeconds) {}

  public record Detail(Playlist playlist, List<Item> items) {
    public Detail {
      items = List.copyOf(items);
    }

    public Detail withItems(List<Item> orderedItems, Instant updatedAt) {
      var numbered =
          IntStream.range(0, orderedItems.size())
              .mapToObj(index -> orderedItems.get(index).atPosition(index + 1))
              .toList();
      var updated =
          new Playlist(
              playlist.id(),
              playlist.name(),
              playlist.description(),
              playlist.createdBy(),
              playlist.createdAt(),
              updatedAt);
      return new Detail(updated, numbered);
    }
  }
}
