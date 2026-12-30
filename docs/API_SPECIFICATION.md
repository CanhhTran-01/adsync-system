# AdSync API Specification

## 1. Conventions

- Base path: `/api/v1`.
- JSON request/response unless uploading a file (`multipart/form-data`).
- UUID identifiers.
- Use DTOs, never expose JPA entities.
- Validate input with Jakarta Validation.
- Paginate list endpoints.
- Require JWT for protected endpoints.
- Return consistent errors.
- Exact DTO fields and enum values should be finalized alongside implementation and reflected in OpenAPI.

### Standard success response (suggested)

```json
{
  "data": {},
  "meta": {}
}
```

For paginated lists, `meta` may contain `page`, `size`, `totalElements`, and `totalPages`. Avoid wrapping every response if that conflicts with an existing repository convention; be consistent.

### Standard error response (suggested)

```json
{
  "timestamp": "2026-12-13T10:00:00Z",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "message": "Request validation failed",
  "details": [
    {
      "field": "name",
      "message": "must not be blank"
    }
  ],
  "path": "/api/v1/campaigns"
}
```

## 2. Authentication and identity

| Method | Endpoint | Purpose | Access |
|---|---|---|---|
| POST | `/auth/login` | Authenticate and issue JWT | Public |
| POST | `/auth/logout` | Planned logout endpoint | Authenticated |
| GET | `/users/me` | Current user profile | Authenticated |
| GET | `/users` | Planned user listing | ADMIN |
| POST | `/users` | Planned user creation | ADMIN |
| PATCH | `/users/{userId}` | Planned user/role/enabled state update | ADMIN |

`POST /api/v1/auth/login` accepts a JSON object with `email` and `password`. Email lookup is case-insensitive. On success it returns HTTP 200 with `accessToken`, `tokenType` (`Bearer`) and `expiresIn` (`3600`, in seconds). Unknown email, wrong password and disabled accounts receive the same `401 INVALID_CREDENTIALS` response.

`GET /api/v1/users/me` requires `Authorization: Bearer <accessToken>` and returns HTTP 200 with `id`, `email`, `displayName` and `role`. Roles and enabled status are loaded from the account on every authenticated request. Missing or invalid tokens return `401 UNAUTHORIZED`, and requests missing a required role return `403 FORBIDDEN`.

The current client can sign out by discarding its token.

## 3. Content: media

| Method | Endpoint | Purpose | Access |
|---|---|---|---|
| POST | `/media` | Upload one file in the `file` multipart part | USER |
| GET | `/media` | Search/list media with pagination and filters | ADMIN (all), USER (own) |
| GET | `/media/{mediaId}` | Get metadata | ADMIN, owner USER |
| DELETE | `/media/{mediaId}` | Planned deletion of unreferenced media | TBD |
| GET | `/media/{mediaId}/download-url` | Planned short-lived download URL | TBD |
| GET | `/media/{mediaId}/thumbnail` | Planned thumbnail retrieval | TBD |

Upload processes the file synchronously and returns `201 Created` with `Location: /api/v1/media/{mediaId}` when the asset reaches `READY`. The backend takes ownership from the signed-in user. Upload and detail responses include `mediaId`, `originalName`, `mediaType`, `mimeType`, `fileExtension`, `fileSize` in bytes, SHA-256 `checksum`, `processingStatus`, `durationSeconds`, `width`, `height`, `hasThumbnail`, `createdBy`, `createdAt` and `updatedAt`. The nullable `createdByName` field displays the uploader's name in admin reads. Duration and dimensions are nullable. Duration is rounded up to whole seconds.

For raw MJPEG uploads, use a `.mjpeg` file containing at least two baseline JPEG frames. The API returns `mediaType: VIDEO`, `mimeType: video/mjpeg` and `fileExtension: mjpeg`. The [first JPEG comment](MEDIA_STORAGE.md) can specify 1–60 fps. At 60 fps, 360 frames return `durationSeconds: 6`. At 30 fps, 1,696 frames return `durationSeconds: 57`. Untagged streams retain 10 fps, so 375 frames return `durationSeconds: 38`. Invalid AdSync frame rates and a single JPEG renamed to `.mjpeg` return `400 INVALID_MEDIA`.

The list returns `items`, `page`, `size`, `totalElements` and `totalPages`. It defaults to page 0, size 20, newest first, and uses `mediaId` to break ties. The maximum page is 100,000 and `size` is 1–100. Optional filters are `mediaType` (`IMAGE`, `VIDEO`, `AUDIO`), `processingStatus` (`UPLOADING`, `PROCESSING`, `READY`, `FAILED`), and `keyword` (case-insensitive literal substring of the original filename, up to 255 characters).

Missing multipart fields, malformed path/query values and out-of-range pagination return `400 VALIDATION_ERROR`. Corrupt or empty content returns `400 INVALID_MEDIA` when detected, unsupported or mismatched signatures return `415 UNSUPPORTED_MEDIA`, and oversized uploads return `413 MEDIA_TOO_LARGE`. Missing media and media owned by another account return `404 MEDIA_NOT_FOUND` to a `USER`. Admin uploads return `403 FORBIDDEN`. Object storage and processor availability failures return `503`.

Rules:
- Enforce configured maximum upload size.
- Validate content type and actual file signature where practical.
- Compute SHA-256 on the server.
- Users can attach only their own `READY` media to a playlist.
- Never expose MinIO credentials.
- Never persist a presigned URL.

## 4. Content: playlists

| Method | Endpoint | Purpose | Access |
|---|---|---|---|
| POST | `/playlists` | Create playlist | USER |
| GET | `/playlists` | List own playlists | USER |
| GET | `/playlists/{playlistId}` | Get playlist and ordered items | Owner USER |
| POST | `/playlists/{playlistId}/items` | Append own media item | Owner USER |
| PATCH | `/playlists/{playlistId}/items/reorder` | Replace item order | Owner USER |
| DELETE | `/playlists/{playlistId}/items/{itemId}` | Remove item | Owner USER |
| PATCH | `/playlists/{playlistId}` | Update playlist name and description | Owner USER |
| DELETE | `/playlists/{playlistId}` | Delete an unreferenced playlist | Owner USER |

Create accepts `name` (required, at most 255 characters) and optional `description`. It returns `201 Created` with a `Location` header and playlist metadata. Metadata contains `playlistId`, `name`, `description`, `createdBy`, `createdAt` and `updatedAt`.

The list returns `items`, `page`, `size`, `totalElements` and `totalPages`. It defaults to page 0, size 20, newest first, and uses the playlist ID to break ties. The maximum page is 100,000 and `size` is 1–100. Details return `playlist` metadata and ordered `items`.

PATCH accepts any combination of `name` and `description`. Omitted fields keep their current values. An explicit `null` clears the description. A supplied name must be nonblank and at most 255 characters. The backend trims the name and returns `400 INVALID_REQUEST_BODY` for an explicit null name or `400 VALIDATION_ERROR` for an invalid name value. The response is `200 OK` with the playlist metadata. A patch that makes no changes preserves `updatedAt`.

DELETE returns `204 No Content` and removes the playlist and its items. Media assets remain in the library. A playlist referenced by a campaign or schedule entry returns `409 PLAYLIST_IN_USE`.

Append accepts `mediaId` and returns `201 Created` with the item. Items include `itemId`, `mediaId`, `originalName`, `mediaType`, `position` and `createdAt`. Only `READY` media can be added. Adding the same media again creates a distinct item. Reorder accepts `itemIds` in the desired order and returns the updated details. Every current item ID must appear exactly once. Remove returns `204 No Content` and closes the gap in positions. Positions start at 1.

Missing or unowned playlists and media assets return `404` with `PLAYLIST_NOT_FOUND` or `MEDIA_NOT_FOUND`. Missing items return `404 PLAYLIST_ITEM_NOT_FOUND`. A media asset that has yet to reach `READY` or has failed returns `409 MEDIA_NOT_READY`. An incomplete or invalid set of item IDs returns `400 INVALID_PLAYLIST_ORDER`. Admin requests return `403 FORBIDDEN`.

## 5. Campaigns

| Method | Endpoint | Purpose | Access |
|---|---|---|---|
| POST | `/campaigns` | Create campaign | USER |
| GET | `/campaigns` | Paginated list of own campaigns | USER |
| GET | `/campaigns/{campaignId}` | Get campaign details and target device IDs | Owner |
| PATCH | `/campaigns/{campaignId}` | Update fields on a draft campaign | Owner |
| DELETE | `/campaigns/{campaignId}` | Delete a draft campaign | Owner |
| PUT | `/campaigns/{campaignId}/devices` | Replace the target device set | Owner |

`POST /api/v1/campaigns` requires `playlistId`, a nonblank `name` of at most 255 characters, ISO-8601 timestamps `startAt` and `endAt`, and an integer `priority`. `description` and a nonnegative integer `targetPlayCount` are optional. The backend trims `name` and truncates timestamps to microseconds. The end time must be after the start time at that precision.

The backend takes `ownerUserId` from the authenticated `USER` and creates the campaign in `DRAFT` status. The response is `201 Created` with `Location: /api/v1/campaigns/{campaignId}`. The response body includes the request fields, `campaignId`, `ownerUserId`, `status`, `createdAt`, and `updatedAt`.

Invalid fields return `400 VALIDATION_ERROR`. An invalid time range returns `400 INVALID_CAMPAIGN_WINDOW`, and a missing playlist or one owned by another account returns `404 PLAYLIST_NOT_FOUND`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`.

`GET /api/v1/campaigns` lists campaigns owned by the authenticated `USER`, newest first by `createdAt` with descending `campaignId` as the tie-breaker. It accepts `page` (0–100,000, default 0) and `size` (1–100, default 20). The `200 OK` response includes `items`, `page`, `size`, `totalElements`, and `totalPages`. Each item uses the same fields as the create response. `items` is empty when the account owns no campaigns or the requested page is beyond the result. Invalid pagination returns `400 VALIDATION_ERROR`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`.

`GET /api/v1/campaigns/{campaignId}` returns `200 OK` with `campaign` (the same fields as the create response), `playlistName` and `deviceIds` (saved target UUIDs in ascending order, or `[]` when no targets are set). An unknown campaign or a campaign owned by another account returns `404 CAMPAIGN_NOT_FOUND`. A malformed ID returns `400 VALIDATION_ERROR`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`.

`PATCH /api/v1/campaigns/{campaignId}` lets the owner update any combination of `playlistId`, `name`, `description`, `startAt`, `endAt`, `priority`, and `targetPlayCount` on a `DRAFT` campaign. Omitted fields keep their values. An explicit `null` clears `description` or `targetPlayCount`. Sending `null` for another editable field returns `400 INVALID_REQUEST_BODY`. The backend validates the merged date range and checks ownership of any replacement playlist. An existing campaign can retain its previously linked playlist and use it for scheduling. The response is `200 OK` with the same fields as the create response. A patch that makes no changes preserves `updatedAt`. Device targeting uses the dedicated `PUT` endpoint.

Invalid field values return `400 VALIDATION_ERROR`. An invalid merged window returns `400 INVALID_CAMPAIGN_WINDOW`. An unknown or unowned campaign returns `404 CAMPAIGN_NOT_FOUND`, and an unknown replacement playlist returns `404 PLAYLIST_NOT_FOUND`. A non-draft campaign returns `409 CAMPAIGN_NOT_DRAFT`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`.

`DELETE /api/v1/campaigns/{campaignId}` deletes the owner's `DRAFT` campaign, its target links, and its entries in draft schedules in a single transaction. Empty affected drafts are deleted. Drafts that still contain other campaigns keep those entries and have their solver score cleared. The playlist and devices remain available. A successful response is `204 No Content`.

An approved, published, or superseded schedule referencing the campaign causes `409 CAMPAIGN_HAS_SCHEDULE_HISTORY`. An unknown, already deleted, or unowned campaign returns `404 CAMPAIGN_NOT_FOUND`. A non-draft campaign returns `409 CAMPAIGN_NOT_DRAFT`. A malformed ID returns `400 VALIDATION_ERROR`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`.

`PUT /api/v1/campaigns/{campaignId}/devices` accepts `{"deviceIds":["<device-id>"]}` and replaces the complete target set. Pass an empty `deviceIds` array to clear the set. Duplicate IDs use their first occurrence. The response is `200 OK` with `campaignId` and the unique `deviceIds` in request order. Sending the same set again preserves the existing target links and campaign timestamp.

Every target must be assigned to the campaign owner. The campaign owner can target offline devices. The whole update fails if any target is invalid. An unknown campaign or one owned by another account returns `404 CAMPAIGN_NOT_FOUND`. An unknown device or one assigned to another account or unassigned returns `404 DEVICE_NOT_FOUND`. Missing or null `deviceIds` and null IDs in the array return `400 VALIDATION_ERROR`. Invalid JSON or malformed UUID values in the body return `400 INVALID_REQUEST_BODY`.

## 6. Device management

| Method | Endpoint | Purpose | Access |
|---|---|---|---|
| POST | `/devices/catalog` | Add an unassigned device to the catalog | ADMIN |
| PATCH | `/devices/{deviceId}` | Update the device name or catalog code | ADMIN |
| POST | `/devices/{deviceId}/api-token` | Issue or replace a device API token | ADMIN |
| PUT | `/devices/{deviceId}/assignment` | Assign a catalog device to a user by email | ADMIN |
| DELETE | `/devices/{deviceId}/assignment?assignmentVersion={version}` | Release the device for reassignment | ADMIN |
| GET | `/devices` | List all or assigned devices | ADMIN / assigned USER |
| GET | `/devices/{deviceId}` | Device details/status | ADMIN / assigned USER |
| GET | `/devices/{deviceId}/commands/{commandId}` | Inspect a command | ADMIN / assigned USER |
| POST | `/devices/{deviceId}/commands` | Queue a PLAY command | Assigned USER |

`POST /users` provisions a `USER` for an `ADMIN`, with `email`, `displayName` and `password`.

`GET /devices` accepts `page` and `size`. An `ADMIN` sees the full catalog. A `USER` sees only devices assigned to their account.

In the `ADMIN` list, each assigned device includes `operatorDisplayName` when the account has a display name. Use `operatorUserId` to determine whether a device is assigned even if its name is unavailable. Unassigned devices, `USER` responses and other device endpoints omit `operatorDisplayName`.

For `ADMIN`, `GET /devices` and `GET /devices/{deviceId}` include `mqttProvisioningStatus`. `NOT_REQUESTED` means provisioning has not started, `PENDING` means the account is queued or being retried, `PROVISIONED` means the broker account is ready, and `FAILED` means provisioning stopped with a failure. `USER` responses omit this field.

`POST /devices/catalog` accepts `deviceCode` and `name`. It creates an unassigned device with `status: OFFLINE`, then returns `201 Created` with `Location` pointing to the device. Device codes are normalized to lowercase. A code already in use returns `409 DEVICE_CODE_EXISTS`.

`PATCH /devices/{deviceId}` accepts `deviceCode`, `name`, or both. Omitted fields keep their values. Codes follow the catalog creation rules and are normalized to lowercase. Supplied names must be nonblank and at most 255 characters, and the backend trims them. The response is `200 OK` with the same fields as the admin device detail response. Missing devices return `404 DEVICE_NOT_FOUND`, duplicate codes return `409 DEVICE_CODE_EXISTS`, invalid field values return `400 VALIDATION_ERROR`, and explicit null values return `400 INVALID_REQUEST_BODY`.

`POST /devices/{deviceId}/api-token` takes no body and returns `201 Created` with `deviceId`, `token` and `Cache-Control: no-store`. Each successful request replaces the device's API token. Only the latest saved token can authenticate device API requests. A missing device returns `404 DEVICE_NOT_FOUND`.

`PUT /devices/{deviceId}/assignment` accepts `{"email":"user@example.com"}` and returns `200 OK` with the device, including `operatorUserId` and `mqttProvisioningStatus`. The first assignment sets the operator and queues MQTT provisioning in one update. Repeating it for the same account preserves the existing provisioning state. An assignment to a different user returns `409 DEVICE_ALREADY_ASSIGNED`. A missing device returns `404 DEVICE_NOT_FOUND`. An email with no active `USER` account returns `404 USER_NOT_FOUND`. A missing or invalid email returns `400 VALIDATION_ERROR`.

`DELETE /devices/{deviceId}/assignment` requires the nonnegative `assignmentVersion` from the device response. It returns `204 No Content` after clearing the owner and campaign targets, advancing the version, and marking pending or sent commands `FAILED` with `DEVICE_UNASSIGNED`. An already unassigned device also returns `204`. A different active version returns `409 DEVICE_ASSIGNMENT_CHANGED`. A missing device returns `404 DEVICE_NOT_FOUND`. The next assignment uses the same token and reuses a provisioned MQTT account.

Full details for devices without an operator are visible only to administrators. `PLAY` accepts `{"type":"PLAY","mediaId":"<uuid>"}` and responds `202 Accepted` with `Location` pointing to the command status. Heartbeat and ACK arrive over authenticated MQTT. HTTP heartbeat remains planned.

Manual `PLAY` requires an online device assigned to the caller and a `READY` media asset owned by the caller. An offline assigned device returns `409 DEVICE_OFFLINE`. A `USER` accessing an unassigned device or one assigned to another account receives `404 DEVICE_NOT_FOUND`. Missing media or media owned by another account returns `404 MEDIA_NOT_FOUND`.

The command status endpoint returns `mediaId` for `PLAY` and `scheduleVersionId` for a `PUBLISH_SCHEDULE` command queued by Scheduling through the Device application service.

## 7. Device cache and playback

| Method | Endpoint | Purpose | Access |
|---|---|---|---|
| POST | `/devices/{deviceId}/cache-events` | Report cache state changes | Device auth |
| GET | `/devices/{deviceId}/media/{mediaId}/download` | Obtain authorized download redirect/URL | Device auth |
| POST | `/devices/{deviceId}/playback-events` | Submit a batch of playback events | Device auth |
| GET | `/device/assignment` | Read the current assignment version and state | Device auth |
| GET | `/playback-logs` | Search playback logs | ADMIN / authorized USER |

`GET /api/v1/device/assignment` uses the device Bearer token and returns `{"assignmentVersion":0,"assigned":true}` with `Cache-Control: no-store`. The device checks this state before restoring a saved schedule or executing a received command.

`POST /api/v1/devices/{deviceId}/playback-events` expects `Authorization: Bearer <device-token>` for the device in the path and a JSON object with an `events` array of 1–100 items. Each event requires a stable UUID `eventId`, ISO-8601 `startedAt` and `endedAt` timestamps, and a nonblank `result` of up to 32 characters. The end can equal the start for an immediate failure. Each item may include `mediaId`, `campaignId`, and `scheduleEntryId` as optional UUIDs. Send the `assignmentVersion` captured when playback began. Legacy events default to version 0. Earlier versions can still synchronize and a version above the device's current version is invalid.

```json
{
  "events": [
    {
      "eventId": "c2d3e4f5-6789-4012-8345-6789abcdef01",
      "startedAt": "2026-12-16T10:00:00Z",
      "endedAt": "2026-12-16T10:00:10Z",
      "result": "COMPLETED"
    }
  ]
}
```

The response is `200 OK` with `inserted` and `duplicates` counts for the batch. The backend inserts each `(deviceId, eventId)` once and keeps the original event when the ID is replayed. When an ID appears more than once in a batch, the first occurrence is used. A matching schedule entry from the device's published history supplies its media and campaign IDs. For other events, the backend keeps references to existing media and campaigns that target the device. Missing, unavailable, or inconsistent schedule references are left empty so a delayed playback event can still be stored.

A missing, malformed, or unknown device token returns `401 INVALID_DEVICE_API_TOKEN` with a Bearer challenge. A valid token for another device returns `403 FORBIDDEN`. Malformed JSON returns `400 INVALID_REQUEST_BODY`. An invalid field, batch size, or time window returns `400 VALIDATION_ERROR`. A batch rejected for validation inserts zero events.

The Simulator should retain unsynchronized events locally and retry after reconnecting. The Backend must not require the Simulator to be online to continue local playback.

`GET /api/v1/playback-logs` lists stored playback results using a signed-in account's access token. An `ADMIN` can see all logs. A `USER` sees logs from the current assignment of devices assigned to that account. Device commands and reports follow the same assignment scope. Filtering by an unknown or inaccessible device returns an empty page.

Optional filters are `deviceId` (UUID) and `from` and `to` (ISO-8601 timestamps). The interval uses `startedAt`, including `from` and excluding `to`. When both are supplied, `to` must be later than `from`. Pagination defaults to `page=0&size=20` and accepts page numbers from 0 to 100,000 and page sizes from 1 to 100. Results sort by `startedAt` descending, then by `playbackLogId` descending.

The `200 OK` response contains `items`, `page`, `size`, `totalElements`, and `totalPages`. Each item contains `playbackLogId`, `eventId`, `deviceId`, `mediaId`, `campaignId`, `scheduleEntryId`, `startedAt`, `endedAt`, `result`, and `receivedAt`. Unavailable media, campaign, and schedule entry references are nullable. A page past the last result retains the authorized total and returns an empty list. Missing or invalid authentication returns `401 UNAUTHORIZED`. Invalid filters or pagination return `400 VALIDATION_ERROR`.

## 8. Scheduling

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/schedules/optimize` | Run Timefold and create a draft |
| GET | `/schedules` | List schedule versions |
| GET | `/schedules/{scheduleVersionId}` | Get version and entries |
| POST | `/schedules/{scheduleVersionId}/approve` | Approve draft |
| POST | `/schedules/{scheduleVersionId}/publish` | Publish approved schedule |
| POST | `/schedules/{scheduleVersionId}/simulate-replanning` | Optional single device-unavailable demo scenario |

`POST /api/v1/schedules/optimize` requires a signed-in `USER`. The JSON body requires a nonempty `campaignIds` array of UUIDs and ISO-8601 `startAt` and `endAt` timestamps. The end must be after the start at microsecond precision. The backend verifies ownership of each campaign and uses the saved target devices assigned to the caller.

A successful response is `201 Created`. It includes `scheduleVersionId`, `versionNumber`, `status` (`DRAFT`), `solverScore`, `createdBy`, `createdAt`, `entries`, and `unassigned`. Each saved entry includes `scheduleEntryId`, `deviceId`, `campaignId`, `playlistId`, `mediaId`, `startAt`, `endAt`, and `status` (`PLANNED`). Unassigned playbacks include `deviceId`, `campaignId`, `playlistId`, `playlistItemId`, `mediaId`, and `durationSeconds`.

Each scheduled entry also includes `overlapsOtherDevice` in the optimize and schedule detail responses. The value is true when its planned interval overlaps a planned interval on another device in the same version. An entry ending exactly when another starts does not overlap.

A positive campaign `targetPlayCount` is evaluated across that campaign's devices within the new draft. Scheduling can include repeats of the shortest playlist item to reduce a shortfall. The `unassigned` array reports original playlist candidates that could not be placed.

Invalid fields or a reversed or empty window return `400 VALIDATION_ERROR`. Malformed JSON, UUIDs, or timestamps return `400 INVALID_REQUEST_BODY`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`. Unknown or unowned campaigns return `404 CAMPAIGN_NOT_FOUND`. A target device unavailable to the caller returns `404 DEVICE_NOT_FOUND`. Non-ready media returns `409 MEDIA_NOT_READY`.

`GET /api/v1/schedules?page=0&size=20` lists the signed-in `USER`'s schedule versions by `createdAt` descending, then `scheduleVersionId` descending. `page` is zero-based and accepts 0–100,000. `size` accepts 1–100. The response has `items`, `page`, `size`, `totalElements`, and `totalPages`. Each item includes `scheduleVersionId`, `versionNumber`, `status`, `solverScore`, `createdBy`, and `createdAt`. A valid page past the last result returns an empty `items` array with pagination metadata.

Invalid pagination parameters return `400 VALIDATION_ERROR`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`.

`GET /api/v1/schedules/{scheduleVersionId}` reads the saved schedule version and its entries as the owning `USER`. The `200 OK` response includes the saved version metadata and `entries` ordered by `startAt`, `deviceId`, and `scheduleEntryId`. An empty version returns `entries: []`. The `unassigned` array is available in the optimization response.

An unknown version or one owned by another account returns `404 SCHEDULE_NOT_FOUND`. A malformed version ID returns `400 VALIDATION_ERROR`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`.

`POST /api/v1/schedules/{scheduleVersionId}/approve` lets the owning `USER` approve a `DRAFT` version. The `200 OK` response contains `scheduleVersionId`, `status` (`APPROVED`), and `approvedAt` in UTC. Repeating approval while the version is `APPROVED` returns the stored approval time. The schedule detail endpoint includes `approvedAt` when recorded.

An unknown or unowned version returns `404 SCHEDULE_NOT_FOUND`. A `PUBLISHED` or `SUPERSEDED` version returns `409 SCHEDULE_NOT_DRAFT`. A malformed version ID returns `400 VALIDATION_ERROR`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`.

`POST /api/v1/schedules/{scheduleVersionId}/publish` accepts `{"confirmed":true}` from the owning `USER`. The backend checks that entries still match the campaign window, target devices, and ready media in the campaign's playlist. It queues one `PUBLISH_SCHEDULE` command for each device with entries and changes the version from `APPROVED` to `PUBLISHED` in the same transaction.

The response is `202 Accepted` and contains `scheduleVersionId`, `status` (`PUBLISHED`), `publishedAt` in UTC, and a `commands` array with `deviceId` and `commandId`. Each command's delivery and ACK status is available at `GET /api/v1/devices/{deviceId}/commands/{commandId}`. Repeating publication of a `PUBLISHED` version returns the original publication time and command IDs. The schedule detail endpoint includes `publishedAt` when recorded.

A missing or false `confirmed` field returns `400 VALIDATION_ERROR`. Missing authentication returns `401 UNAUTHORIZED`, and roles other than `USER` receive `403 FORBIDDEN`. An unknown or unowned version returns `404 SCHEDULE_NOT_FOUND`. A draft or superseded version returns `409 SCHEDULE_NOT_APPROVED`. An approved version with no entries returns `409 SCHEDULE_EMPTY`. Entries that no longer match the campaign or playlist return `409 SCHEDULE_INPUT_CHANGED`. Device assignment and media-readiness checks may also return `404 DEVICE_NOT_FOUND` or `409 MEDIA_NOT_READY`.

## 9. AI workflows

The workflows below describe the roles, inputs, and expected outcomes.

| Workflow | Roles and scope | Input or trigger | Expected result |
|---|---|---|---|
| AI-assisted scheduling | `USER`, for owned campaigns | A Vietnamese request and confirmation of the resolved campaigns and time window | A Timefold draft and an AI explanation. The existing approval and publication actions remain explicit. |
| AI operations summary | `ADMIN` for authorized system-wide data, `USER` for assigned devices | The user runs the operations summary tool | Device status, schedule acknowledgements, playback activity, and the period covered |
| AI campaign playback reconciliation | `USER`, for owned campaigns | A campaign and the reporting period | Campaign target, planned and completed playbacks, remaining playbacks toward the target, and differences by device |

Apply the account's permissions before reading workflow data. Spring Boot validates inputs and calculates metrics. Use `COMPLETED` playback events for completed counts and `startAt` or `startedAt` as the time basis for planned or actual playback respectively. The selected chat provider interprets structured inputs and explains the returned data. Use the Scheduling API in section 8 for explicit approval and publishing.

### 9.1 AI scheduling preview

`POST /api/v1/ai/scheduling/preview` requires a signed-in `USER`. Send nonblank `text` of up to 2,000 characters and a valid `timeZone` such as `Asia/Ho_Chi_Minh`. The backend interprets relative dates using its current time in that zone.

```json
{
  "text": "Xếp lịch chiến dịch Tết Vui ngày 19/12/2026 từ 8h đến 10h",
  "timeZone": "Asia/Ho_Chi_Minh"
}
```

Send `Accept: text/event-stream, application/json`. A valid request opens a `200 OK` SSE response. Each named event carries a JSON object in `data`. The server sends comment-only keep-alives while waiting for model output. The stream closes after `done` or `error` and has a 15-minute total timeout.

Across all AI workflows, append each `token.text` fragment as it arrives, preserving spaces exactly. Spring sends formatted facts in short fragments and forwards validated model commentary incrementally. A fragment can contain just part of a word. The saved explanation is the concatenation of the fragments for that step.

| Event | Data | Client behavior |
| --- | --- | --- |
| `step` | `step` (`campaigns` or `window`) and `status` (`started` or `completed`) | Update the relevant step indicator. The first event is sent before the model call. |
| `preview` | Ordered `campaigns`, proposed UTC bounds `startAt` and `endAt`, and `needsClarification` | Show the details of the corresponding steps as they complete. |
| `token` | `step` and `text` | Append the explanation text under the corresponding step. |
| `done` | `id` of the saved analysis session | Mark the stream complete and enable **Xem và xác nhận**. |
| `error` | Application `code` and `status` | Display the error beside any progress already received. |

Each campaign match contains `requestedName`, `status` (`MATCHED`, `NOT_FOUND`, or `AMBIGUOUS`), and `candidates`. Each candidate contains `campaignId`, `name`, and its own UTC `startAt` and `endAt` validity bounds. A missing proposed bound is `null`. The campaign commentary streams before the window step starts. In the confirmation popup, let the user correct the proposed campaigns and window, and choose one candidate for each ambiguous name.

Before streaming, authentication failures return `401 UNAUTHORIZED`, other roles receive `403 FORBIDDEN`, and invalid input returns `400 VALIDATION_ERROR` or `400 INVALID_REQUEST_BODY`. After streaming starts, failures arrive through `error`, including `AI_INVALID_RESPONSE` for unusable model output and `AI_PROVIDER_UNAVAILABLE` for a failed provider request.

### 9.2 AI scheduling session draft and history

After the signed-in `USER` confirms the inputs, send `campaignIds`, `startAt`, and `endAt` to `POST /api/v1/ai/scheduling/sessions/{id}/draft` with `Accept: text/event-stream, application/json`. Scheduling validates the inputs and creates a Timefold draft. The AI session keeps the original analysis, confirmed inputs and draft result together.

| Event | Data |
| --- | --- |
| `step` | `step: "draft"` and status `started` or `completed`. |
| `draft` | `scheduleVersionId`, `versionNumber`, `scheduledEntries`, `solverScore`, `unassigned`, and the `confirmation`. |
| `token` | `step: "draft"` and a fragment of the draft explanation in `text`. |
| `saving` | Empty object. The server is saving the final explanation. |
| `done` | Session `id` and the saved `explanation`. |
| `error` | Application `code` and HTTP `status`. |

Retry with the same confirmed inputs, or omit the body to resume an attached draft. Both reuse the attached version. Different inputs for a session with a draft return an SSE error with `AI_SCHEDULING_ALREADY_CONFIRMED` and status 409. A finished session returns the saved explanation.

`GET /api/v1/ai/scheduling/sessions?page=0` returns `items` of `{id, window: {from, to}}` with `hasNext`. `GET /api/v1/ai/scheduling/sessions/{id}` also returns `request`, `preview`, `campaignCommentary`, `windowCommentary`, `draft` and `draftCommentary`. The window records the analysis run. A session can be reopened before confirmation, or after draft creation while its explanation is still pending. `DELETE /api/v1/ai/scheduling/sessions/{id}` removes the session and returns 204. Read and delete return `404 AI_SCHEDULING_SESSION_NOT_FOUND` for missing or inaccessible sessions. The draft remains available through the Scheduling API.

#### Standalone draft explanation

To explain a saved draft independently of an AI session, send `POST /api/v1/ai/scheduling/drafts/{draftId}/explanation` with its `scheduleVersionId` and `Accept: text/event-stream, application/json`. The request has an empty body and requires the owning `USER`. The endpoint reads the saved version, including versions whose approval status has since changed. Missing versions and versions owned by another account return `404 SCHEDULE_NOT_FOUND` before streaming.

The explanation uses the count of saved entries, distinct campaigns and devices with scheduled entries, the first start and last end in UTC, and the saved Timefold score. For drafts with zero entries, explain that no plays were scheduled. Unassigned candidates are available in the separate optimize response.

The `200 OK` stream uses the same keep-alives and timeout as the preview. Append each `token` event's `text` and end on `done` with an empty object. If an `error` event supplies `code` and `status`, show the explanation failure beside the saved draft and let the user retry the same request. A retry reads the same saved version and leaves its schedule lifecycle intact.

### 9.3 AI operations summary

`POST /api/v1/ai/operations/summary` starts a report on demand for `ADMIN` and `USER`. Send `{}` or `{"note":"Tập trung vào các lệnh chưa có ACK"}` with an optional note of up to 1,000 characters. The server uses the 24 hours ending when the request starts. `ADMIN` sees system-wide totals. `USER` sees totals for assigned devices only.

Send `Accept: text/event-stream, application/json`. Use the same keep-alives and timeout as the preview. The four steps, in order, are `DEVICES`, `ACKNOWLEDGEMENTS`, `PLAYBACK`, and `SUMMARY`.

| Event | Data |
| --- | --- |
| `period` | UTC `from` (inclusive) and `to` (exclusive). Device status reflects the time of the run. |
| `step` | `step` and `status` (`started` or `completed`). `completed` means the step's evidence is ready for explanation. |
| `metrics` | `step`, numeric `counts`, and up to 20 corresponding records in `details` for one of the first three steps. |
| `token` | `step` and a text fragment to append to that step's explanation. |
| `saving` | Empty object. The server is saving the completed report. |
| `done` | `id` of the saved session. |
| `error` | Application `code` and HTTP `status`. The client can keep numbers already received and rerun the report. |

Device counts are `total`, `online`, and `offline`. The online count uses the same heartbeat timeout as the device list. ACK counts are `total`, `acknowledged`, `awaitingAck` (`PENDING` or `SENT`), `failed`, and `expired`. These are current command states for `PUBLISH_SCHEDULE` commands created in the reporting period. Playback counts are `recorded`, `completed` (`COMPLETED` result), and `reportingDevices` (distinct devices with at least one recorded event). The playback period applies to `started_at`. Report zero activity as a lack of recorded evidence where applicable.

Device details include name, code, online state and last contact. Schedule command details include device name, status, creation time and ACK time. Playback details include device name, start, end and result. Each step reads the counts and detail records from the same account-scoped database snapshot. The LLM receives aggregate counts.

`GET /api/v1/ai/operations/sessions?page=0` returns `items` of `{id, window: {from, to}}` and `hasNext`, ordered newest first with 10 items per page. `GET /api/v1/ai/operations/sessions/{id}` returns `id`, `window`, and `report`. The report contains `facts` and `details` keyed by `devices`, `acknowledgements`, and `playback`, as well as `explanations` keyed by step and the optional `note`. Older sessions can have null `details`. `DELETE /api/v1/ai/operations/sessions/{id}` returns `204`. History is private to the originating account and role. Read and delete return `404 AI_OPERATIONS_SESSION_NOT_FOUND` for missing or inaccessible sessions.

### 9.4 AI campaign playback reconciliation

`POST /api/v1/ai/reconciliation/campaigns/{campaignId}` requires the campaign-owning `USER`. Send ISO-8601 `from` and `to` timestamps and an optional `note` of up to 1,000 characters. The period includes `from` and excludes `to`, at microsecond precision. Invalid periods return `400 VALIDATION_ERROR`. An unknown or unowned campaign returns `404 CAMPAIGN_NOT_FOUND` before the stream starts. `ADMIN` receives `403 FORBIDDEN`.

Send `Accept: text/event-stream, application/json`. The `period`, `step`, `metrics`, `token`, `saving`, `done`, and `error` events follow the operations summary envelope. The four ordered steps and corresponding `metrics.counts` are:

| Step | Metrics |
| --- | --- |
| `TARGET` | `campaignId`, `name`, `playTarget`, and campaign `startAt` and `endAt`. An unset target is `null`. |
| `PLANNED` | `planned`, `devicesWithPlays`, and `targetDevicesWithoutFullEvidence`. Count scheduled starts from successful schedule ACKs using the observed ACK timestamp as the start of each version's effective period on the device. A newer confirmed publication ends the prior period. An older command acknowledged late cannot replace a newer confirmed publication. Count only scoped devices and entries for the selected campaign. |
| `COMPLETED` | `completed` within the report period, `completedTowardTarget` since the start of the campaign, `remaining`, and `countedThrough` (the earlier of the campaign end and the time the report was requested). The count uses `COMPLETED` events by `started_at`. `remaining` is the campaign target minus the amount counted toward the target, floored at zero, or `null` when the campaign has no target. |
| `DIFFERENCES` | Array of `{deviceId, name, planned, completed, difference, scheduleEvidenceFrom}`. `difference` is completed minus planned. `scheduleEvidenceFrom` is the first observed ACK for the device, or `null` when there is no confirmation evidence before the period ends. |

`playTarget` and `remaining` are decimal strings when set to preserve the full `BIGINT` range. Planned figures are based on observed ACKs and can be incomplete where ACK evidence is missing. Playback logs may arrive later after a device reconnects.

`GET /api/v1/ai/reconciliation/sessions?page=0` returns `items` of `{id, campaignName, window}` and `hasNext` with 10 items per page, newest saved first. `GET /api/v1/ai/reconciliation/sessions/{id}` returns `id`, `window`, and `report` with `facts` (`target`, `planned`, `actual`, `devices`), `explanations` keyed by step, and `note`. `DELETE /api/v1/ai/reconciliation/sessions/{id}` returns `204`. Read and delete return `404 AI_RECONCILIATION_SESSION_NOT_FOUND` for missing, inaccessible, or different-workflow sessions.

## 10. API status codes

For identity errors, the backend derives the public code, message and HTTP status from `ErrorCode`. Protected endpoints return `401 UNAUTHORIZED` with `WWW-Authenticate: Bearer` when authentication is missing or invalid. An authenticated request that lacks permission returns `403 FORBIDDEN`.

Use conventional status codes:

- `200 OK`: successful read/update/action.
- `201 Created`: resource created.
- `202 Accepted`: asynchronous processing started.
- `204 No Content`: successful delete with no response body.
- `400 Bad Request`: malformed or invalid request.
- `401 Unauthorized`: missing/invalid authentication.
- `403 Forbidden`: authenticated but not permitted.
- `404 Not Found`: resource not found.
- `409 Conflict`: duplicate, invalid lifecycle transition, or referenced resource conflict.
- `413 Payload Too Large`: upload exceeds configured limit.
- `422 Unprocessable Entity`: semantically invalid business operation, if adopted consistently.
- `500 Internal Server Error`: unexpected failure.

## 11. OpenAPI

Expose Swagger UI only in configured development/demo environments unless explicitly secured. Document authentication, DTO schemas, pagination, error responses, and multipart upload. Keep this document and generated OpenAPI contract aligned.
