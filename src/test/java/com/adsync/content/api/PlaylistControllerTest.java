package com.adsync.content.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.content.application.PlaylistService;
import com.adsync.content.domain.Playlist;
import com.adsync.content.domain.Playlist.MetadataChanges;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class PlaylistControllerTest {
  private final PlaylistService service = mock(PlaylistService.class);
  private final PlaylistController controller = new PlaylistController(service);
  private final JsonMapper json = new JsonMapper();
  private final UUID id = UUID.randomUUID();
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "Operator", Role.USER);

  @Test
  void passesOnlyTheRequestedFieldsToTheOwnerScopedUpdate() {
    var request = json.readValue("{\"description\":null}", UpdatePlaylistRequest.class);
    var changes = new MetadataChanges(null, null, true);
    Instant now = Instant.parse("2026-12-15T10:00:00Z");
    var saved = new Playlist(id, "Demo", null, user.id(), now, now);
    when(service.updateMetadata(id, changes, user.id())).thenReturn(saved);

    assertThat(controller.updateMetadata(id, request, user))
        .isEqualTo(PlaylistController.PlaylistResponse.from(saved));
    assertThat(json.readValue("{\"name\":\"New\"}", UpdatePlaylistRequest.class).toChanges())
        .isEqualTo(new MetadataChanges("New", null, false));
    assertThatThrownBy(() -> json.readValue("{\"name\":null}", UpdatePlaylistRequest.class))
        .isInstanceOf(JacksonException.class);
  }

  @Test
  void deletesInTheCurrentUsersScope() {
    controller.delete(id, user);
    verify(service).delete(id, user.id());
  }
}
