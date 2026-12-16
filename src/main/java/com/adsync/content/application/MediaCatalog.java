package com.adsync.content.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.application.IdentityService;
import com.adsync.identity.domain.UserAccount.Role;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MediaCatalog {
  private final MediaAssets assets;
  private final IdentityService identity;

  public Page<MediaAsset> list(
      CurrentUser user, Type type, Status status, String keyword, Pageable page) {
    UUID ownerId = user.role() == Role.ADMIN ? null : user.id();
    return assets.findAll(ownerId, type, status, keyword, page);
  }

  public MediaAsset get(CurrentUser user, UUID mediaId) {
    var media =
        user.role() == Role.ADMIN
            ? assets.findById(mediaId)
            : assets.findByIdAndCreatedBy(mediaId, user.id());
    return media.orElseThrow(() -> new AppException(ErrorCode.MEDIA_NOT_FOUND));
  }

  public Map<UUID, String> uploaderNames(CurrentUser user, List<MediaAsset> media) {
    if (user.role() != Role.ADMIN || media.isEmpty()) {
      return Map.of();
    }
    return identity.findDisplayNames(media.stream().map(MediaAsset::createdBy).distinct().toList());
  }
}
