package com.adsync.content.api;

import com.adsync.content.application.PlaylistService;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.content.domain.Playlist;
import com.adsync.content.domain.Playlist.Detail;
import com.adsync.content.domain.Playlist.Item;
import com.adsync.identity.application.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/playlists")
@RequiredArgsConstructor
class PlaylistController {
  private final PlaylistService playlists;

  @PostMapping
  ResponseEntity<PlaylistResponse> create(
      @Valid @RequestBody CreatePlaylistRequest request,
      @AuthenticationPrincipal CurrentUser user) {
    Playlist playlist = playlists.create(request.name(), request.description(), user.id());
    return ResponseEntity.created(URI.create("/api/v1/playlists/" + playlist.id()))
        .body(PlaylistResponse.from(playlist));
  }

  @GetMapping
  PlaylistPage list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    var pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    var results = playlists.list(user.id(), pageRequest);
    return new PlaylistPage(
        results.map(PlaylistResponse::from).getContent(),
        results.getNumber(),
        results.getSize(),
        results.getTotalElements(),
        results.getTotalPages());
  }

  @GetMapping("/{playlistId}")
  PlaylistDetail get(@PathVariable UUID playlistId, @AuthenticationPrincipal CurrentUser user) {
    return PlaylistDetail.from(playlists.getOwned(playlistId, user.id()));
  }

  @PatchMapping("/{playlistId}")
  PlaylistResponse updateMetadata(
      @PathVariable UUID playlistId,
      @Valid @RequestBody UpdatePlaylistRequest request,
      @AuthenticationPrincipal CurrentUser user) {
    return PlaylistResponse.from(
        playlists.updateMetadata(playlistId, request.toChanges(), user.id()));
  }

  @DeleteMapping("/{playlistId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable UUID playlistId, @AuthenticationPrincipal CurrentUser user) {
    playlists.delete(playlistId, user.id());
  }

  @PostMapping("/{playlistId}/items")
  @ResponseStatus(HttpStatus.CREATED)
  PlaylistItemResponse append(
      @PathVariable UUID playlistId,
      @Valid @RequestBody AddItemRequest request,
      @AuthenticationPrincipal CurrentUser user) {
    return PlaylistItemResponse.from(playlists.append(playlistId, request.mediaId(), user.id()));
  }

  @PatchMapping("/{playlistId}/items/reorder")
  PlaylistDetail reorder(
      @PathVariable UUID playlistId,
      @Valid @RequestBody ReorderRequest request,
      @AuthenticationPrincipal CurrentUser user) {
    return PlaylistDetail.from(playlists.reorder(playlistId, request.itemIds(), user.id()));
  }

  @DeleteMapping("/{playlistId}/items/{itemId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(
      @PathVariable UUID playlistId,
      @PathVariable UUID itemId,
      @AuthenticationPrincipal CurrentUser user) {
    playlists.remove(playlistId, itemId, user.id());
  }

  record CreatePlaylistRequest(@NotBlank @Size(max = 255) String name, String description) {}

  record AddItemRequest(@NotNull UUID mediaId) {}

  record ReorderRequest(@NotNull List<@NotNull UUID> itemIds) {}

  record PlaylistPage(
      List<PlaylistResponse> items, int page, int size, long totalElements, int totalPages) {}

  record PlaylistDetail(PlaylistResponse playlist, List<PlaylistItemResponse> items) {
    static PlaylistDetail from(Detail detail) {
      return new PlaylistDetail(
          PlaylistResponse.from(detail.playlist()),
          detail.items().stream().map(PlaylistItemResponse::from).toList());
    }
  }

  record PlaylistResponse(
      UUID playlistId,
      String name,
      String description,
      UUID createdBy,
      Instant createdAt,
      Instant updatedAt) {
    static PlaylistResponse from(Playlist playlist) {
      return new PlaylistResponse(
          playlist.id(),
          playlist.name(),
          playlist.description(),
          playlist.createdBy(),
          playlist.createdAt(),
          playlist.updatedAt());
    }
  }

  record PlaylistItemResponse(
      UUID itemId,
      UUID mediaId,
      String originalName,
      Type mediaType,
      int position,
      Instant createdAt) {
    static PlaylistItemResponse from(Item item) {
      return new PlaylistItemResponse(
          item.id(),
          item.mediaId(),
          item.originalName(),
          item.mediaType(),
          item.position(),
          item.createdAt());
    }
  }
}
