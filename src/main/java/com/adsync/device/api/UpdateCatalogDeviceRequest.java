package com.adsync.device.api;

import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.CatalogMetadataChanges;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

class UpdateCatalogDeviceRequest {
  @JsonSetter(nulls = Nulls.FAIL)
  @Pattern(regexp = Device.CODE_PATTERN)
  private String deviceCode;

  @JsonSetter(nulls = Nulls.FAIL)
  @Size(max = 255)
  private String name;

  CatalogMetadataChanges toChanges() {
    return new CatalogMetadataChanges(deviceCode, name);
  }
}
