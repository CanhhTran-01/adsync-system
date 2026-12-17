package com.adsync.common.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {
  VALIDATION_ERROR("VALIDATION_ERROR", "Request validation failed", HttpStatus.BAD_REQUEST),
  INVALID_REQUEST_BODY(
      "INVALID_REQUEST_BODY", "Request body must be valid JSON", HttpStatus.BAD_REQUEST),
  INVALID_CREDENTIALS("INVALID_CREDENTIALS", "Invalid credentials", HttpStatus.UNAUTHORIZED),
  UNAUTHORIZED("UNAUTHORIZED", "A valid access token is required", HttpStatus.UNAUTHORIZED),
  FORBIDDEN("FORBIDDEN", "You do not have permission", HttpStatus.FORBIDDEN),
  MEDIA_TOO_LARGE(
      "MEDIA_TOO_LARGE", "Media exceeds the upload limit", HttpStatus.CONTENT_TOO_LARGE),
  INVALID_MEDIA("INVALID_MEDIA", "Media is empty, corrupt or invalid", HttpStatus.BAD_REQUEST),
  UNSUPPORTED_MEDIA(
      "UNSUPPORTED_MEDIA",
      "Media format is unsupported or does not match the filename",
      HttpStatus.UNSUPPORTED_MEDIA_TYPE),
  MEDIA_NOT_FOUND("MEDIA_NOT_FOUND", "Media asset was not found", HttpStatus.NOT_FOUND),
  MEDIA_STORAGE_UNAVAILABLE(
      "MEDIA_STORAGE_UNAVAILABLE",
      "Media storage is temporarily unavailable",
      HttpStatus.SERVICE_UNAVAILABLE),
  MEDIA_PROCESSOR_UNAVAILABLE(
      "MEDIA_PROCESSOR_UNAVAILABLE",
      "Media processing is temporarily unavailable",
      HttpStatus.SERVICE_UNAVAILABLE),
  MEDIA_UPLOAD_FAILED(
      "MEDIA_UPLOAD_FAILED", "Media upload failed", HttpStatus.INTERNAL_SERVER_ERROR),
  MEDIA_NOT_READY("MEDIA_NOT_READY", "Media asset is not ready", HttpStatus.CONFLICT),
  PLAYLIST_NOT_FOUND("PLAYLIST_NOT_FOUND", "Playlist was not found", HttpStatus.NOT_FOUND),
  PLAYLIST_ITEM_NOT_FOUND(
      "PLAYLIST_ITEM_NOT_FOUND", "Item was not found in the playlist", HttpStatus.NOT_FOUND),
  INVALID_PLAYLIST_ORDER(
      "INVALID_PLAYLIST_ORDER",
      "Order must contain every current playlist item exactly once",
      HttpStatus.BAD_REQUEST),
  INVALID_CAMPAIGN_WINDOW(
      "INVALID_CAMPAIGN_WINDOW",
      "Campaign end time must be after its start time",
      HttpStatus.BAD_REQUEST),
  CAMPAIGN_NOT_FOUND("CAMPAIGN_NOT_FOUND", "Campaign was not found", HttpStatus.NOT_FOUND),
  CAMPAIGN_NOT_DRAFT("CAMPAIGN_NOT_DRAFT", "Campaign must be a draft", HttpStatus.CONFLICT),
  CAMPAIGN_HAS_SCHEDULE_HISTORY(
      "CAMPAIGN_HAS_SCHEDULE_HISTORY",
      "Campaign is referenced by an approved, published or superseded schedule",
      HttpStatus.CONFLICT),
  SCHEDULE_NOT_FOUND("SCHEDULE_NOT_FOUND", "Schedule version was not found", HttpStatus.NOT_FOUND),
  SCHEDULE_NOT_DRAFT("SCHEDULE_NOT_DRAFT", "Schedule version must be a draft", HttpStatus.CONFLICT),
  SCHEDULE_NOT_APPROVED(
      "SCHEDULE_NOT_APPROVED", "Schedule version must be approved", HttpStatus.CONFLICT),
  SCHEDULE_EMPTY("SCHEDULE_EMPTY", "Schedule version has no entries", HttpStatus.CONFLICT),
  SCHEDULE_INPUT_CHANGED(
      "SCHEDULE_INPUT_CHANGED",
      "A scheduled entry no longer matches its campaign or playlist",
      HttpStatus.CONFLICT),
  DEVICE_NOT_FOUND("DEVICE_NOT_FOUND", "Device was not found", HttpStatus.NOT_FOUND),
  INVALID_DEVICE_API_TOKEN(
      "INVALID_DEVICE_API_TOKEN", "A valid device API token is required", HttpStatus.UNAUTHORIZED),
  DEVICE_MQTT_CONFIGURATION_NOT_READY(
      "DEVICE_MQTT_CONFIGURATION_NOT_READY",
      "Device MQTT configuration is not ready",
      HttpStatus.CONFLICT),
  DEVICE_API_TOKEN_ALREADY_ISSUED(
      "DEVICE_API_TOKEN_ALREADY_ISSUED",
      "Device API token has already been issued",
      HttpStatus.CONFLICT),
  DEVICE_OFFLINE("DEVICE_OFFLINE", "Device is offline", HttpStatus.CONFLICT),
  DEVICE_ALREADY_ASSIGNED(
      "DEVICE_ALREADY_ASSIGNED", "Device is already assigned to another user", HttpStatus.CONFLICT),
  DEVICE_ASSIGNMENT_CHANGED(
      "DEVICE_ASSIGNMENT_CHANGED", "Device assignment has changed", HttpStatus.CONFLICT),
  DEVICE_CODE_EXISTS(
      "DEVICE_CODE_EXISTS", "Device code is already registered", HttpStatus.CONFLICT),
  USER_EMAIL_EXISTS("USER_EMAIL_EXISTS", "Email is already registered", HttpStatus.CONFLICT),
  USER_NOT_FOUND("USER_NOT_FOUND", "Active user account was not found", HttpStatus.NOT_FOUND),
  COMMAND_PAYLOAD_TOO_LARGE(
      "COMMAND_PAYLOAD_TOO_LARGE",
      "Schedule command exceeds the MQTT payload limit",
      HttpStatus.CONTENT_TOO_LARGE),
  DEVICE_COMMAND_NOT_FOUND(
      "DEVICE_COMMAND_NOT_FOUND", "Device command was not found", HttpStatus.NOT_FOUND),
  AI_INVALID_RESPONSE(
      "AI_INVALID_RESPONSE", "AI returned an unusable response", HttpStatus.BAD_GATEWAY),
  AI_PROVIDER_UNAVAILABLE(
      "AI_PROVIDER_UNAVAILABLE", "AI provider is unavailable", HttpStatus.SERVICE_UNAVAILABLE),
  AI_PREVIEW_FAILED(
      "AI_PREVIEW_FAILED", "AI scheduling preview failed", HttpStatus.INTERNAL_SERVER_ERROR),
  AI_EXPLANATION_FAILED(
      "AI_EXPLANATION_FAILED", "AI schedule explanation failed", HttpStatus.INTERNAL_SERVER_ERROR),
  AI_SCHEDULING_SESSION_NOT_FOUND(
      "AI_SCHEDULING_SESSION_NOT_FOUND",
      "AI scheduling session was not found",
      HttpStatus.NOT_FOUND),
  AI_SCHEDULING_ALREADY_CONFIRMED(
      "AI_SCHEDULING_ALREADY_CONFIRMED",
      "AI scheduling session already has a confirmed draft",
      HttpStatus.CONFLICT),
  AI_OPERATIONS_FAILED(
      "AI_OPERATIONS_FAILED", "AI operations summary failed", HttpStatus.INTERNAL_SERVER_ERROR),
  AI_OPERATIONS_SESSION_NOT_FOUND(
      "AI_OPERATIONS_SESSION_NOT_FOUND",
      "Operations summary session was not found",
      HttpStatus.NOT_FOUND),
  AI_RECONCILIATION_FAILED(
      "AI_RECONCILIATION_FAILED",
      "Campaign reconciliation failed",
      HttpStatus.INTERNAL_SERVER_ERROR),
  AI_RECONCILIATION_SESSION_NOT_FOUND(
      "AI_RECONCILIATION_SESSION_NOT_FOUND",
      "Campaign reconciliation session was not found",
      HttpStatus.NOT_FOUND);

  private final String code;
  private final String message;
  private final HttpStatus httpStatus;
}
