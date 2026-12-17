package com.adsync.content.api;

import com.adsync.content.domain.Playlist.MetadataChanges;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Size;

class UpdatePlaylistRequest {
  @JsonSetter(nulls = Nulls.FAIL)
  @Size(max = 255)
  private String name;

  private String description;
  private boolean descriptionProvided;

  @JsonSetter
  void setDescription(String description) {
    this.description = description;
    descriptionProvided = true;
  }

  MetadataChanges toChanges() {
    return new MetadataChanges(name, description, descriptionProvided);
  }
}
