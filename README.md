# AdSync

AdSync is a local-first Spring Boot backend for smart advertising. The local setup runs Spring Boot on the host and uses Docker Compose for PostgreSQL 18 with pgvector, MinIO, and Mosquitto.

## Run locally

Install JDK 21 and Docker with Compose. Run the commands below from the repository root with the Docker Engine running.

If `.env` is missing or empty, copy the example before starting Compose. Keep entries in `KEY=value` form so Spring Boot can read the same file. The example credentials are for local development.

```powershell
Copy-Item .env.example .env
```

```powershell
docker compose up -d --wait
.\mvnw.cmd spring-boot:run
```

The first Compose run builds MinIO from its pinned Community Edition source release. Flyway enables the PostgreSQL `vector` extension during the first backend startup. Hibernate validates the schema at startup.

| Service | Default local address |
| --- | --- |
| Backend | `http://localhost:8083` |
| PostgreSQL | `127.0.0.1:5434` |
| MinIO S3 API | `http://127.0.0.1:9000` |
| MinIO Console | `http://127.0.0.1:9001` |
| Mosquitto (MQTT 3.1.1) | `tcp://127.0.0.1:1883` |

Use the `MINIO_ROOT_USER` and `MINIO_ROOT_PASSWORD` values from `.env` to sign into the console. Mosquitto requires credentials. Compose binds published ports to `127.0.0.1` by default. Change the corresponding port in `.env` if a service port is already in use.

## Sign in to the backend

Set `ADSYNC_ADMIN_EMAIL` and `ADSYNC_ADMIN_PASSWORD` in `.env`, then start or restart Spring Boot. The backend creates the administrator if the email is unused. Later starts preserve the existing account and password. The password must contain at least one non-whitespace character and fit within BCrypt's 72-byte UTF-8 limit.

This PowerShell example prompts for credentials and calls the two identity endpoints.

```powershell
$credential = Get-Credential -Message 'Enter the AdSync admin email and password'
$body = @{
    email = $credential.UserName
    password = $credential.GetNetworkCredential().Password
} | ConvertTo-Json
$login = Invoke-RestMethod -Method Post -Uri 'http://localhost:8083/api/v1/auth/login' `
    -ContentType 'application/json' -Body $body
Invoke-RestMethod -Uri 'http://localhost:8083/api/v1/users/me' `
    -Headers @{ Authorization = "Bearer $($login.accessToken)" }
```

Login returns `accessToken`, `tokenType` and `expiresIn` in seconds. Tokens expire after one hour. `/users/me` returns `id`, `email`, `displayName` and the current `role` (`ADMIN` or `USER`).

By default the local backend generates a signing key each time it starts, so restarting ends existing sign-ins. To keep tokens valid across restarts, set `ADSYNC_JWT_SECRET` in `.env` to a Base64-encoded random key of at least 32 bytes. Store the key in `.env` and keep that file private.

## Upload and browse media

Install FFmpeg and FFprobe on the backend host. Put both executables on `PATH`, or set `ADSYNC_FFMPEG_PATH` and `ADSYNC_FFPROBE_PATH` in `.env` to their executable paths. Use forward slashes in Windows paths, for example `D:/tools/ffmpeg/bin/ffmpeg.exe`.

With PostgreSQL and MinIO running, use the administrator token from the sign-in example. The first upload creates the private `adsync-media` bucket if needed.

```powershell
$headers = @{ Authorization = "Bearer $($login.accessToken)" }
curl.exe --fail-with-body -H "Authorization: Bearer $($login.accessToken)" `
    -F 'file=@./banner.png' 'http://localhost:8083/api/v1/media'
Invoke-RestMethod -Uri 'http://localhost:8083/api/v1/media?processingStatus=READY&page=0&size=20' `
    -Headers $headers
```

An upload returns `201 Created` with a `mediaId`, `processingStatus: READY`, checksum and metadata. Use `GET /api/v1/media/{mediaId}` to look it up. Both `ADMIN` and `USER` can browse metadata. The list supports `mediaType`, `processingStatus` and `keyword` filters.

The allowlist covers JPEG, PNG, MP4 with a video track, MP3 and WAV. Images and videos get JPEG thumbnails. The defaults allow 50 MB per file and 51 MB per multipart request. To change them, set `ADSYNC_MEDIA_MAX_FILE_SIZE` and `ADSYNC_MEDIA_MAX_REQUEST_SIZE`, leaving room for multipart headers.

## Create a playlist

Use the administrator token from the sign-in example and at least one `READY` media asset.

```powershell
$api = 'http://localhost:8083/api/v1'
$headers = @{ Authorization = "Bearer $($login.accessToken)" }
$ready = Invoke-RestMethod -Uri "$api/media?processingStatus=READY" -Headers $headers
$playlist = Invoke-RestMethod -Method Post -Uri "$api/playlists" -Headers $headers `
    -ContentType 'application/json' -Body '{"name":"Evening ads"}'
$playlistUrl = "$api/playlists/$($playlist.playlistId)"
Invoke-RestMethod -Method Post -Uri "$playlistUrl/items" -Headers $headers `
    -ContentType 'application/json' -Body (@{ mediaId = $ready.items[0].mediaId } | ConvertTo-Json)
Invoke-RestMethod -Uri $playlistUrl -Headers $headers
```

Signed-in users can list playlists at `GET /api/v1/playlists?page=0&size=20` and open details. Details include the `playlist` metadata and its ordered `items`. Administrators can append `READY` media, remove a playlist item, or send all current `itemIds` in the desired order to `PATCH /api/v1/playlists/{playlistId}/items/reorder`. Positions start at 1 and remain contiguous after a removal. Reusing media creates a separate playlist item each time.

## Create a campaign draft

Sign in as a `USER` and use that login response for `$login`. Use a playlist that an administrator has already created. The backend takes ownership from the signed-in account.

```powershell
$api = 'http://localhost:8083/api/v1'
$headers = @{ Authorization = "Bearer $($login.accessToken)" }
$playlists = Invoke-RestMethod -Uri "$api/playlists" -Headers $headers
$start = [DateTime]::UtcNow.AddMinutes(5)
$body = @{
    playlistId = $playlists.items[0].playlistId
    name = 'Evening campaign'
    startAt = $start.ToString('o')
    endAt = $start.AddHours(1).ToString('o')
    priority = 1
} | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$api/campaigns" -Headers $headers `
    -ContentType 'application/json' -Body $body
```

The response is `201 Created` and includes `campaignId`, `ownerUserId` and status `DRAFT`. You can also supply `description` and a nonnegative `targetPlayCount`.

Use `GET /api/v1/campaigns?page=0&size=20` to list campaigns owned by the signed-in `USER`, newest first. The response contains `items`, `page`, `size`, `totalElements`, and `totalPages`.

Use `GET /api/v1/campaigns/{campaignId}` as the campaign owner to read its `campaign` details and saved `deviceIds`. A campaign with no targets returns an empty `deviceIds` array.

Use `PATCH /api/v1/campaigns/{campaignId}` to edit a draft. Send only the fields you want to change, such as `{"name":"Evening campaign","targetPlayCount":null}` to rename it and clear its play target.

Use `DELETE /api/v1/campaigns/{campaignId}` as the owner to remove a draft and its target links. The endpoint returns `204 No Content` on success. Its playlist and devices remain available.

As the campaign owner, call `PUT /api/v1/campaigns/{campaignId}/devices` with `{"deviceIds":["<device-id>"]}` to replace the target set. Choose devices with approved registrations assigned to your account. Use `{"deviceIds":[]}` to clear the set. The response includes the campaign ID and saved device IDs.

## Register a device and send a playback command

An `ADMIN` provisions `USER` accounts. A `USER` can submit a device registration and track its approval status. The assigned `USER` can issue `PLAY` for approved devices. The administrator can inspect any device and its command results.

As `ADMIN`, add a device to the catalog with `POST /api/v1/devices/catalog` and `{"deviceCode":"screen-01","name":"Lobby screen"}`. A `USER` can browse the catalog with `GET /api/v1/devices/available?page=0&size=20`. The response contains the IDs, codes, and names of available devices.

1. As `ADMIN`, call `POST /api/v1/users` with `email`, `displayName` and `password` to provision a `USER`. Sign in with that account to get its operator token. If a `USER` account already exists, use its ID.
2. As `USER`, select a catalog device and call `POST /api/v1/devices/register` with `{"deviceId":"<device-id>"}`. The response shows the device reserved for your account with `approvalStatus: PENDING`. As `ADMIN`, list pending requests with `GET /api/v1/devices?approvalStatus=PENDING`, then call `POST /api/v1/devices/approve` to approve requests or `POST /api/v1/devices/reject` to reject them. Both accept `{"deviceIds":["<device-id>"]}` with one or more IDs and return the reviewed devices.
3. Enable the automatic provisioning worker and the Dynamic Security broker as described below. As `ADMIN`, call `POST /api/v1/devices/{deviceId}/api-token` and save the device token returned on issuance.
4. On the device, call `GET /api/v1/device/mqtt-config` with `Authorization: Bearer <device-token>`. If AdSync returns `409`, wait and try again. Once provisioning succeeds, the response supplies `deviceId`, `username`, and `password` for the device's MQTT connection.
5. Connect the device using MQTT 3.1.1 and its MQTT account. Subscribe with QoS 1 to `adsync/devices/{deviceId}/commands`. Publish a non-retained heartbeat every 10–15 seconds to `adsync/devices/{deviceId}/heartbeat`, for example `{"deviceId":"<device-id>","sentAt":"<current UTC ISO-8601 time>","softwareVersion":"1.0"}`. The backend records heartbeats for `APPROVED` devices and reports `ONLINE` for 45 seconds after the last accepted heartbeat. Use `GET /api/v1/devices/{deviceId}` to inspect status.
6. As the assigned `USER`, send `{"type":"PLAY","mediaId":"<ready-media-id>"}` to `POST /api/v1/devices/{deviceId}/commands`. Poll the URL in the `202 Accepted` response's `Location` header to inspect command status.

The device receives `commandId`, `deviceId`, `issuedAt`, `expiresAt` and a `payload` with `mediaId`, `downloadUrl`, `checksumSha256` and `mediaType`. Download over HTTP, verify SHA-256 before playback, respect `expiresAt`, and deduplicate by `commandId`. A retry has the same `commandId` and a fresh download URL. Send a non-retained application ACK with `commandId`, `deviceId` and `status` to `adsync/devices/{deviceId}/acknowledgements` at QoS 1. Use `SUCCEEDED` when the player has started playback or `FAILED` when playback could not start. When receiving a duplicate, resubmit the previous result. The backend reports `ACKNOWLEDGED` on `SUCCEEDED`. It sends at most three times and closes unconfirmed commands after the retry window or expiry.

`PLAY` supports ready media, including short MP4 videos. The device player supplies codec support. The backend supplies the original uploaded file through a temporary URL.

## Run Mosquitto with Dynamic Security for development

Set distinct values for `ADSYNC_MQTT_PASSWORD` and `ADSYNC_MQTT_PROVISIONER_PASSWORD` in `.env`, then start the broker with the development override.

```powershell
docker compose -f compose.yaml -f compose.mqtt-dynamic.yaml up -d --wait mosquitto
```

On first startup, the broker initializes `adsync-backend` for command and telemetry topics and `adsync-provisioner` for the Dynamic Security control API. The override publishes MQTT and WebSocket ports on loopback and persists the broker accounts in `mosquitto-dynamic-data`.

To provision MQTT accounts automatically after registration approval, set `ADSYNC_MQTT_PROVISIONING_ENABLED=true` and configure `ADSYNC_MQTT_CREDENTIAL_KEY` with 32 random bytes encoded as Base64. Keep the same key across backend restarts. After restarting Spring Boot, the worker processes up to 10 due devices per batch and waits five seconds between batches. Each device receives its own broker account with permissions on its own heartbeat, acknowledgement and command topics.

## Run the browser Simulator

The [browser Simulator](simulator/README.md) plays images and short videos using the same MQTT commands as a device. Enable Dynamic Security and automatic provisioning for this flow. Open `http://localhost:8083/simulator/index.html` and enter the device token issued by an administrator. The Simulator fetches its own MQTT credentials and connects over `ws://127.0.0.1:9002/mqtt` by default.

## Run the frontend

With Node.js 24, open a separate terminal at the repository root and run:

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

Open the URL printed by Vite, typically `http://localhost:5173`. During development, Vite forwards `/api` requests to Spring Boot on port `8083`. In `frontend/`, run `npm.cmd run build` to type-check the source and build the frontend to `dist/`. On macOS or Linux, use `npm` in place of `npm.cmd`.

With the backend running, sign in through the web app using the configured admin account. The media library supports filename search, type and status filters, pagination, and metadata details. Administrators can upload from **Tải tệp lên**. Use **Tài khoản** to see the current profile or sign out. The remember option keeps the session when reloading the current tab. Signing out clears the saved session in that tab.

Open **Thiết bị** to manage the device workflow. Administrators add catalog devices, issue device tokens, and approve or reject selected requests. Users submit requests from **Thiết bị còn trống** and monitor progress in **Thiết bị của tôi**. On an online approved device, choose **Phát**, select a ready image or video, and wait for the device acknowledgement.

Open **Playlist** to browse playlists and see the playback order. Administrators can create playlists, add ready media, and remove items. Reorder by dragging the handle or using the up and down buttons, then select **Lưu thứ tự** to save the new order.

## Format Java

Spotless formats Java sources with Google Java Format. Run `spotless:apply` to fix formatting and `spotless:check` to check formatting.

```powershell
.\mvnw.cmd spotless:apply
.\mvnw.cmd spotless:check
```

`./mvnw verify` (or `.\mvnw.cmd verify` on Windows) also runs the formatting check as part of the build.

## Verify and stop

Run Maven to compile the project and run its unit test suite.

```powershell
.\mvnw.cmd test
```

On macOS or Linux, use `./mvnw` in place of `.\mvnw.cmd`.

After the backend starts, check the service status and confirm the Flyway migration with the example database credentials.

```powershell
docker compose ps
docker compose exec postgres psql -U adsync -d adsync -c 'SELECT version, description, success FROM flyway_schema_history;'
docker compose exec postgres psql -U adsync -d adsync -c 'SELECT CAST(ARRAY[1, 2, 3] AS vector);'
```

Stop the backend with Ctrl+C and run `docker compose down` to stop the services. Named volumes preserve their data across restarts.
