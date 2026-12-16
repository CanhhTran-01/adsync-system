package com.adsync.content.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.application.IdentityService;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class MediaCatalogTest {
  private final MediaAssets assets = mock(MediaAssets.class);
  private final IdentityService identity = mock(IdentityService.class);
  private final MediaCatalog catalog = new MediaCatalog(assets, identity);
  private final CurrentUser owner = account(Role.USER);
  private final CurrentUser admin = account(Role.ADMIN);
  private final MediaAsset media =
      new MediaAsset(
          UUID.randomUUID(),
          "banner.png",
          MediaFormat.PNG,
          100,
          "checksum",
          "original.png",
          null,
          Status.READY,
          null,
          owner.id(),
          Instant.EPOCH,
          Instant.EPOCH);

  @Test
  void preservesFiltersAndPaginationWhileScopingTheListToTheOwner() {
    var page = PageRequest.of(1, 10);
    var result = new PageImpl<>(List.of(media), page, 11);
    when(assets.findAll(owner.id(), Type.IMAGE, Status.READY, "banner", page)).thenReturn(result);

    assertThat(catalog.list(owner, Type.IMAGE, Status.READY, "banner", page)).isSameAs(result);
  }

  @Test
  void administratorCanReadAcrossOwnersAndResolveUploaderNames() {
    var page = PageRequest.of(0, 10);
    var result = new PageImpl<>(List.of(media), page, 1);
    when(assets.findAll(null, null, null, null, page)).thenReturn(result);
    when(assets.findById(media.id())).thenReturn(Optional.of(media));
    when(identity.findDisplayNames(List.of(owner.id())))
        .thenReturn(Map.of(owner.id(), "Advertiser"));

    assertThat(catalog.list(admin, null, null, null, page)).isSameAs(result);
    assertThat(catalog.get(admin, media.id())).isEqualTo(media);
    assertThat(catalog.uploaderNames(admin, List.of(media, media)))
        .containsExactlyEntriesOf(Map.of(owner.id(), "Advertiser"));
  }

  @Test
  void onlyTheOwnerCanReadMediaAsAUser() {
    when(assets.findById(media.id())).thenReturn(Optional.of(media));
    when(assets.findByIdAndCreatedBy(media.id(), owner.id())).thenReturn(Optional.of(media));

    assertThat(catalog.get(owner, media.id())).isEqualTo(media);
    assertThatThrownBy(() -> catalog.get(account(Role.USER), media.id()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.MEDIA_NOT_FOUND));
    assertThat(catalog.uploaderNames(owner, List.of(media))).isEmpty();
    verifyNoInteractions(identity);
  }

  private static CurrentUser account(Role role) {
    return new CurrentUser(UUID.randomUUID(), "account@example.test", "Account", role);
  }
}
