package com.adsync.campaign.application;

import static java.util.stream.Collectors.groupingBy;

import com.adsync.campaign.domain.Campaign;
import com.adsync.campaign.domain.Campaign.Changes;
import com.adsync.campaign.domain.Campaign.Detail;
import com.adsync.campaign.domain.Campaign.Details;
import com.adsync.campaign.domain.Campaign.NameMatch;
import com.adsync.campaign.domain.Campaign.Status;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.PlaylistService;
import com.adsync.device.application.DeviceService;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CampaignService {
  private final Campaigns campaigns;
  private final PlaylistService playlists;
  private final DeviceService devices;
  private final CampaignScheduleCleanup scheduleCleanup;

  @Transactional
  public Campaign create(CurrentUser user, Details details) {
    requireUser(user);
    Details normalized = normalize(details);
    playlists.requireOwned(normalized.playlistId(), user.id());

    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    var campaign = new Campaign(UUID.randomUUID(), user.id(), normalized, Status.DRAFT, now, now);
    campaigns.create(campaign);
    return campaign;
  }

  @Transactional(readOnly = true)
  public Page<Campaign> list(CurrentUser user, Pageable page) {
    requireUser(user);
    return campaigns.listForOwner(user.id(), page);
  }

  @Transactional(readOnly = true)
  public List<NameMatch> matchOwnedNames(CurrentUser user, List<String> names) {
    requireUser(user);
    // Giữ thứ tự tên được nhắc và chỉ tra tên lặp một lần.
    var requestedNames = new LinkedHashMap<String, String>();
    for (var name : names) {
      var trimmed = name.strip();
      if (!trimmed.isEmpty()) {
        requestedNames.putIfAbsent(normalizeName(trimmed), trimmed);
      }
    }
    if (requestedNames.isEmpty()) {
      return List.of();
    }

    var candidates =
        campaigns
            .findByNormalizedNamesForOwner(user.id(), List.copyOf(requestedNames.keySet()))
            .stream()
            .collect(groupingBy(candidate -> normalizeName(candidate.name())));
    return requestedNames.entrySet().stream()
        .map(
            name ->
                new NameMatch(name.getValue(), candidates.getOrDefault(name.getKey(), List.of())))
        .toList();
  }

  @Transactional(readOnly = true)
  public Detail get(CurrentUser user, UUID campaignId) {
    requireUser(user);
    return campaigns
        .findDetailForOwner(campaignId, user.id())
        .orElseThrow(() -> new AppException(ErrorCode.CAMPAIGN_NOT_FOUND));
  }

  @Transactional(readOnly = true)
  public DetailWithPlaylist getWithPlaylistName(CurrentUser user, UUID campaignId) {
    Detail detail = get(user, campaignId);
    return new DetailWithPlaylist(
        detail, playlists.getName(detail.campaign().details().playlistId()));
  }

  @Transactional
  public Campaign update(CurrentUser user, UUID campaignId, Changes changes) {
    Campaign current = requireOwnedDraftForUpdate(user, campaignId);

    // Áp dụng các trường được gửi trên dữ liệu mới nhất rồi kiểm tra toàn bộ bản nháp.
    Details details = normalize(changes.applyTo(current.details()));
    if (details.equals(current.details())) {
      return current;
    }
    if (!details.playlistId().equals(current.details().playlistId())) {
      playlists.requireOwned(details.playlistId(), user.id());
    }

    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
    var campaign =
        new Campaign(
            campaignId, current.ownerUserId(), details, current.status(), current.createdAt(), now);
    campaigns.update(campaign);
    return campaign;
  }

  @Transactional
  public void delete(CurrentUser user, UUID campaignId) {
    requireUser(user);
    Campaign campaign =
        campaigns
            .findOwnedForDeletion(campaignId, user.id())
            .orElseThrow(() -> new AppException(ErrorCode.CAMPAIGN_NOT_FOUND));
    requireDraft(campaign);

    scheduleCleanup.removeDraftReferences(campaignId);
    campaigns.delete(campaignId);
  }

  @Transactional
  public List<UUID> replaceDevices(CurrentUser user, UUID campaignId, List<UUID> deviceIds) {
    requireOwnedForUpdate(user, campaignId);

    // Kiểm tra quyền với toàn bộ thiết bị trước khi thay danh sách trong cùng giao dịch.
    List<UUID> distinctIds = deviceIds.stream().distinct().toList();
    distinctIds.stream().sorted().forEach(id -> devices.requireAssignmentForUpdate(user, id));
    campaigns.replaceDevices(campaignId, distinctIds, Instant.now().truncatedTo(ChronoUnit.MICROS));
    return distinctIds;
  }

  private Campaign requireOwnedDraftForUpdate(CurrentUser user, UUID campaignId) {
    Campaign campaign = requireOwnedForUpdate(user, campaignId);
    requireDraft(campaign);
    return campaign;
  }

  private static void requireDraft(Campaign campaign) {
    if (campaign.status() != Status.DRAFT) {
      throw new AppException(ErrorCode.CAMPAIGN_NOT_DRAFT);
    }
  }

  private Campaign requireOwnedForUpdate(CurrentUser user, UUID campaignId) {
    requireUser(user);
    return campaigns
        .findOwnedForUpdate(campaignId, user.id())
        .orElseThrow(() -> new AppException(ErrorCode.CAMPAIGN_NOT_FOUND));
  }

  private static void requireUser(CurrentUser user) {
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
  }

  private static String normalizeName(String name) {
    return name.toLowerCase(Locale.ROOT);
  }

  private static Details normalize(Details details) {
    // Kiểm tra khoảng thời gian theo độ chính xác mà PostgreSQL lưu.
    Instant startAt = details.startAt().truncatedTo(ChronoUnit.MICROS);
    Instant endAt = details.endAt().truncatedTo(ChronoUnit.MICROS);
    if (!endAt.isAfter(startAt)) {
      throw new AppException(ErrorCode.INVALID_CAMPAIGN_WINDOW);
    }
    String name = details.name().strip();
    if (name.isEmpty() || (details.targetPlayCount() != null && details.targetPlayCount() < 0)) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }
    return new Details(
        details.playlistId(),
        name,
        details.description(),
        startAt,
        endAt,
        details.priority(),
        details.targetPlayCount());
  }

  public record DetailWithPlaylist(Detail detail, String playlistName) {}
}
