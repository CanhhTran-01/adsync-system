package com.adsync.campaign.domain;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record Campaign(
    UUID id,
    UUID ownerUserId,
    Details details,
    Status status,
    Instant createdAt,
    Instant updatedAt) {

  public record Details(
      UUID playlistId,
      String name,
      String description,
      Instant startAt,
      Instant endAt,
      int priority,
      Long targetPlayCount) {}

  public record Changes(
      UUID playlistId,
      String name,
      String description,
      boolean descriptionProvided,
      Instant startAt,
      Instant endAt,
      Integer priority,
      Long targetPlayCount,
      boolean targetPlayCountProvided) {
    public Details applyTo(Details current) {
      return new Details(
          Objects.requireNonNullElse(playlistId, current.playlistId()),
          Objects.requireNonNullElse(name, current.name()),
          descriptionProvided ? description : current.description(),
          Objects.requireNonNullElse(startAt, current.startAt()),
          Objects.requireNonNullElse(endAt, current.endAt()),
          Objects.requireNonNullElse(priority, current.priority()),
          targetPlayCountProvided ? targetPlayCount : current.targetPlayCount());
    }
  }

  public record Detail(Campaign campaign, List<UUID> deviceIds) {
    public Detail {
      deviceIds = List.copyOf(deviceIds);
    }
  }

  public record NameMatch(String requestedName, List<Candidate> candidates) {
    public NameMatch {
      candidates = List.copyOf(candidates);
    }

    public MatchStatus status() {
      return switch (candidates.size()) {
        case 0 -> MatchStatus.NOT_FOUND;
        case 1 -> MatchStatus.MATCHED;
        default -> MatchStatus.AMBIGUOUS;
      };
    }

    public record Candidate(UUID id, String name, Instant startAt, Instant endAt) {}

    public enum MatchStatus {
      MATCHED,
      NOT_FOUND,
      AMBIGUOUS
    }
  }

  public enum Status {
    DRAFT
  }
}
