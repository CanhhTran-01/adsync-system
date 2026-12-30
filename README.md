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

## Run AdSync Mobile on a phone from Windows

Use Node.js 24, a compatible Expo Go for SDK 58, and the backend setup above. The separate React Native checkout must be in `React-Native-Nhung\` beside `frontend\`. If dependencies are missing, run `npm.cmd ci` in each of those two directories.

1. Connect the PC and phone to the same trusted Wi-Fi. Double-click `start-mobile.bat` in the repository root. It reuses the AdSync API on `127.0.0.1:8083` or starts Docker Compose and Spring Boot. The web dashboard and ESP32 emulator are optional.
2. Keep the terminal open and scan the QR code with Expo Go. The launcher sets the API address to `http://<Wi-Fi IPv4>:5181` and starts Expo on port `8082`. If the phone remembers a previous server, enter the printed address under **Địa chỉ máy chủ**.
3. Sign in with the same **AdSync** account as the dashboard. An administrator sees the device inventory, media and operational reports. A user sees their assigned devices, content, campaigns and schedules. Refresh the tab after making changes on another client.
4. Double-click `stop-mobile.bat` to stop this launcher's Vite and Expo processes. Restart Mobile after switching Wi-Fi. To also stop the shared local backend, web dashboard, emulator and Compose services, use `stop-adsync.bat` when you are finished with them.

To use the phone as a playback device, assign a separate device to a user and enter its token under **Khác → Trình chiếu → Ghép nối thiết bị**. Keep the Player screen open. Issuing a replacement token invalidates the existing one. The shared Vite proxy forwards `/api/` to Spring Boot, `/mqtt` to the Mosquitto WebSocket port and signed GET requests for `/adsync-media/originals/` to MinIO. Keep Docker ports on loopback. The proxy reads `MQTT_WS_PORT` and `MINIO_API_PORT` from the root `.env`. Use this HTTP/WS setup only on a trusted development network.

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

With PostgreSQL and MinIO running, sign in as a `USER` and use that login response for `$login`. An administrator can create a user from the **Tài khoản** page. The first upload creates the private `adsync-media` bucket if needed.

```powershell
$headers = @{ Authorization = "Bearer $($login.accessToken)" }
curl.exe --fail-with-body -H "Authorization: Bearer $($login.accessToken)" `
    -F 'file=@./banner.png' 'http://localhost:8083/api/v1/media'
Invoke-RestMethod -Uri 'http://localhost:8083/api/v1/media?processingStatus=READY&page=0&size=20' `
    -Headers $headers
```

An upload returns `201 Created` with a `mediaId`, `processingStatus: READY`, checksum and metadata. Use `GET /api/v1/media/{mediaId}` to look it up. A `USER` sees their own files. An `ADMIN` can browse all media metadata and see who uploaded each file. The list supports `mediaType`, `processingStatus` and `keyword` filters.

The upload API accepts JPEG, PNG, MP4 with a video track, raw MJPEG (`.mjpeg`), MP3 and WAV. Images and videos get JPEG thumbnails. The defaults allow 50 MB per file and 51 MB per multipart request. To change them, set `ADSYNC_MEDIA_MAX_FILE_SIZE` and `ADSYNC_MEDIA_MAX_REQUEST_SIZE`, leaving room for multipart headers.

## Create a playlist

Use a `USER` token and at least one `READY` media asset uploaded by that account.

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

A `USER` can list their own playlists at `GET /api/v1/playlists?page=0&size=20` and open details. Details include the `playlist` metadata and its ordered `items`. Owners can append their own `READY` media, remove a playlist item, or send all current `itemIds` in the desired order to `PATCH /api/v1/playlists/{playlistId}/items/reorder`. Positions start at 1 and remain contiguous after a removal. Reusing media creates a separate playlist item each time.

Use `PATCH /api/v1/playlists/{playlistId}` as the playlist owner to change `name` or `description`. The response contains the updated metadata. Omitted fields keep their values, and `"description": null` clears the description. Use `DELETE /api/v1/playlists/{playlistId}` to remove the playlist and its items while retaining their media in the library. Deletion returns `204 No Content`, or `409 PLAYLIST_IN_USE` when a campaign or schedule entry still references it.

## Create a campaign draft

Sign in as a `USER`, use that login response for `$login`, and choose a playlist you created. The backend takes ownership from the signed-in account. Existing campaigns linked to an administrator-created playlist can retain and schedule that playlist.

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

As the campaign owner, call `PUT /api/v1/campaigns/{campaignId}/devices` with `{"deviceIds":["<device-id>"]}` to replace the target set. Choose devices assigned to your account. Use `{"deviceIds":[]}` to clear the set. The response includes the campaign ID and saved device IDs.

## Optimize and save a schedule draft

Use the campaign owner's token and a campaign with target devices and ready playlist media.

```powershell
$campaignId = '<owned-campaign-id>'
$campaign = (Invoke-RestMethod -Uri "$api/campaigns/$campaignId" -Headers $headers).campaign
$body = @{
    campaignIds = @($campaign.campaignId)
    startAt = $campaign.startAt
    endAt = $campaign.endAt
} | ConvertTo-Json
$draft = Invoke-RestMethod -Method Post -Uri "$api/schedules/optimize" -Headers $headers `
    -ContentType 'application/json' -Body $body
```

The response is `201 Created` with the saved `scheduleVersionId`, `DRAFT` status, solver score, and scheduled entries. The `unassigned` array lists playbacks for which the solver found no placement. When playbacks compete for the same device and time, the solver assigns a larger soft penalty to leaving a higher-priority campaign's playback unassigned.

A positive `targetPlayCount` is a soft goal for the total scheduled playbacks across a campaign's target devices in the draft. The solver can repeat the shortest playlist item to close the gap, with up to 128 repeat candidates per campaign and subject to the scheduling window. The `unassigned` array covers the original playlist candidates.

When a campaign targets more than one playback, the scheduler distributes the free time across the plays on each screen within the intersection of the campaign and request windows. Three 10-second plays in an empty 08:00–10:00 window start at 08:00, 08:40 and 09:20. Occupied slots can reduce the gaps. The scheduler keeps the selected plays, checks for overlaps and recalculates the Timefold score before saving.

List your saved schedule versions, newest first, with `GET /api/v1/schedules?page=0&size=20`. Each item includes its `scheduleVersionId` for opening the saved schedule.

Open a saved schedule as its owner with `GET /api/v1/schedules/{scheduleVersionId}`. The response includes its stored metadata and entries in chronological order.

```powershell
Invoke-RestMethod -Uri "$api/schedules/$($draft.scheduleVersionId)" -Headers $headers
```

Approve a draft as its owner. The response includes the `APPROVED` status and the recorded approval time.

```powershell
Invoke-RestMethod -Method Post -Uri "$api/schedules/$($draft.scheduleVersionId)/approve" -Headers $headers
```

Publish the approved schedule after confirming. The backend returns `202 Accepted`, saves the `PUBLISHED` status, and queues one `PUBLISH_SCHEDULE` command for each device that has schedule entries. Each command ID identifies the device's delivery and ACK status. Repeating the request returns the original publication time and command IDs.

```powershell
$publication = Invoke-RestMethod -Method Post -Uri "$api/schedules/$($draft.scheduleVersionId)/publish" -Headers $headers `
    -ContentType 'application/json' -Body '{"confirmed":true}'
$publication.commands | ForEach-Object {
    Invoke-RestMethod -Uri "$api/devices/$($_.deviceId)/commands/$($_.commandId)" -Headers $headers
}
```

## Assign a device and send a playback command

An `ADMIN` provisions `USER` accounts and assigns devices by email. A `USER` can see their assigned devices and send `PLAY` when a device is online. The administrator can inspect any device and its command results.

As `ADMIN`, add a device to the catalog with `POST /api/v1/devices/catalog` and `{"deviceCode":"screen-01","name":"Lobby screen"}`.

To edit a catalog device, choose **Chỉnh sửa** in **Thiết bị** or send `PATCH /api/v1/devices/{deviceId}` as `ADMIN`. Send `name`, `deviceCode`, or both. The endpoint returns the updated device. Codes are normalized to lowercase and a duplicate code returns `409 DEVICE_CODE_EXISTS`. Device connections use the device UUID and its existing credentials.

1. As `ADMIN`, call `POST /api/v1/users` with `email`, `displayName` and `password` to provision a `USER`, or use an existing active `USER` account.
2. As `ADMIN`, call `PUT /api/v1/devices/{deviceId}/assignment` with `{"email":"user@example.com"}`. The first assignment queues MQTT provisioning. The same user can sign in and see the device in `GET /api/v1/devices?page=0&size=20`. An assignment to another user returns `409 DEVICE_ALREADY_ASSIGNED`.
3. Enable the automatic provisioning worker and the Dynamic Security broker as described below. As `ADMIN`, call `POST /api/v1/devices/{deviceId}/api-token` and save the returned device token. To replace the token, call the same endpoint or choose **Cấp token** again. Each successful issuance invalidates the previous token, so update the device or Simulator with the latest token.
4. On the device, call `GET /api/v1/device/mqtt-config` with `Authorization: Bearer <device-token>`. If AdSync returns `409`, wait and try again. Once provisioning succeeds, the response supplies `deviceId`, `username`, and `password` for the device's MQTT connection.
5. Connect the device using MQTT 3.1.1 and its MQTT account. Subscribe with QoS 1 to `adsync/devices/{deviceId}/commands`. Publish a non-retained heartbeat every 10–15 seconds to `adsync/devices/{deviceId}/heartbeat`, for example `{"deviceId":"<device-id>","sentAt":"<current UTC ISO-8601 time>","softwareVersion":"1.0"}`. The backend reports `ONLINE` for 45 seconds after the last accepted heartbeat. Use `GET /api/v1/devices/{deviceId}` to inspect status.
6. As the assigned `USER`, send `{"type":"PLAY","mediaId":"<ready-media-id>"}` to `POST /api/v1/devices/{deviceId}/commands`. Poll the URL in the `202 Accepted` response's `Location` header to inspect command status.

The device receives `commandId`, `deviceId`, `issuedAt`, `expiresAt` and a `payload` with `mediaId`, `downloadUrl`, `checksumSha256` and `mediaType`. Download over HTTP, verify SHA-256 before playback, respect `expiresAt`, and deduplicate by `commandId`. A retry has the same `commandId` and a fresh download URL. Send a non-retained application ACK with `commandId`, `deviceId` and `status` to `adsync/devices/{deviceId}/acknowledgements` at QoS 1. Use `SUCCEEDED` when the player has started playback or `FAILED` when playback could not start. When receiving a duplicate, resubmit the previous result. The backend reports `ACKNOWLEDGED` on `SUCCEEDED`. It sends at most three times and closes unconfirmed commands after the retry window or expiry.

Submit playback results with `POST /api/v1/devices/{deviceId}/playback-events` and the same device Bearer token. Send 1–100 events in an `events` array. Each event has an `eventId`, `startedAt`, `endedAt`, and `result`, plus optional `mediaId`, `campaignId`, and `scheduleEntryId`. Preserve each event UUID when retrying. The backend returns `200 OK` with `inserted` and `duplicates` counts and preserves events it has already stored.

Use a signed-in account's access token to list playback logs at `GET /api/v1/playback-logs?page=0&size=20`. An `ADMIN` sees all results. A `USER` sees logs from devices assigned to their account. Filter by `deviceId` or an ISO-8601 window on the playback start time with `from` (inclusive) and `to` (exclusive). Results are newest first.

`PLAY` supplies the original media through a temporary URL. For ESP32-S3 QEMU, use baseline JPEG or prepare a raw MJPEG file from the source video with `python AdSync-Esp32/tools/convert_to_mjpeg.py input.mp4 output.mjpeg --fps 30`. Select the source frame rate (1–60 fps). Use `--fps 60` for 60 fps material. Update the firmware, viewer and backend together before uploading a tagged clip. The browser Simulator plays the same silent MJPEG files as ESP32 and also supports browser-compatible MP4. Untagged MJPEG uses 10 fps. The backend does not transcode uploads.

To transfer a device, use **Thiết bị → Bỏ gán**, confirm, then choose **Gán thiết bị** and enter the next user's email. The API equivalent is `DELETE /api/v1/devices/{deviceId}/assignment?assignmentVersion=<version>` followed by the existing assignment request. The Simulator keeps its device token and stops the previous assignment's playback once it checks in with AdSync.

On upgrade, Flyway preserves devices that were assigned and approved, along with their MQTT configuration and device tokens. Catalog devices with a pending or rejected request become unassigned and can be assigned by an administrator.

## Run Mosquitto with Dynamic Security for development

Set distinct values for `ADSYNC_MQTT_PASSWORD` and `ADSYNC_MQTT_PROVISIONER_PASSWORD` in `.env`, then start the broker with the development override.

```powershell
docker compose -f compose.yaml -f compose.mqtt-dynamic.yaml up -d --wait mosquitto
```

On first startup, the broker initializes `adsync-backend` for command and telemetry topics and `adsync-provisioner` for the Dynamic Security control API. The override publishes MQTT and WebSocket ports on loopback and persists the broker accounts in `mosquitto-dynamic-data`.

To provision MQTT accounts automatically after assignment, set `ADSYNC_MQTT_PROVISIONING_ENABLED=true` and configure `ADSYNC_MQTT_CREDENTIAL_KEY` with 32 random bytes encoded as Base64. Keep the same key across backend restarts. After restarting Spring Boot, the worker processes up to 10 due devices per batch and waits five seconds between batches. Each device receives its own broker account with permissions on its own heartbeat, acknowledgement and command topics.

## Run the browser Simulator

To play a video on both an ESP32 and a Simulator, upload one raw `.mjpeg` file and follow the [shared campaign instructions](simulator/README.md#phát-cùng-video-với-esp32). Check both start times in the draft before publishing.

The [browser Simulator](simulator/README.md) plays images and short videos using the same MQTT commands as a device. Enable Dynamic Security and automatic provisioning for this flow. Open `http://localhost:8083/simulator/index.html` to choose an instance, or open `/simulator/simulator_1/index.html` and `/simulator/simulator_2/index.html` directly. Enter a different device token in each tab to test two devices. Both instances fetch their own MQTT credentials and connect over `ws://127.0.0.1:9002/mqtt` by default. The old `/simulator_1/index.html` and `/simulator_2/index.html` URLs redirect to their respective pages.

## Build and run Adsync.exe on Windows

Install Node.js 24 and JDK 21 to build. From the repository root, run:

```powershell
cd frontend
npm.cmd ci
npm.cmd run build:desktop
```

Open `frontend\release\Adsync.exe` from File Explorer. It is a portable Windows app. The build packages the React UI and the Simulator into the Spring Boot JAR and bundles the JAR and Docker Compose definitions in the executable.

On the machine that runs the app:

1. Install Java 21 and Docker Desktop with its Linux container engine. Make `java` and `docker` available on `PATH`. For media processing, also install FFmpeg and FFprobe or set their paths as described in [media setup](#upload-and-browse-media).
2. Copy your working AdSync `.env` to `%APPDATA%\Adsync\.env`. If you open the app first, it creates a template there. Fill it using the [local setup](#run-locally), [administrator setup](#sign-in-to-the-backend), and [MQTT setup](#run-mosquitto-with-dynamic-security-for-development) instructions. Configure `ADSYNC_MQTT_PROVISIONING_ENABLED=true` to use the Dynamic Security Compose override and provision Simulator accounts. Start local Ollama and install the configured model to use AI.
3. Double-click `Adsync.exe` and sign in. The app starts Docker Desktop if needed, waits for PostgreSQL, MinIO, and Mosquitto, and then opens the UI at `http://127.0.0.1:8083`.

For a combined Windows demo, run `start-adsync.bat` first and wait for the backend to start. Both Windows launchers serve `frontend/dist` on port 8083 alongside the API and Simulator, building the UI if missing. Rebuild it after frontend changes. Electron reuses that backend. If Electron starts first, the launchers reuse its API and leave Docker running when you stop the dashboard. Keep the app that started the backend open until the other clients are finished. A standalone development JVM without the packaged UI must be stopped before opening Electron.

The Windows launcher places two ESP32 viewers side by side on the primary screen. Each window title shows its configured device name and code. The launcher uses a different local flash image and serial port for each board.

| Position | Window title | Flash image under `.adsync-local` | Serial port | Log under `.adsync-local/run` |
| --- | --- | --- | --- | --- |
| Left | ESP32-S3 QEMU • esp32-qemu | `flash.bin` | 15555 | `Viewer.log` |
| Right | Quầy ESP32 • live-2245-03 | `flash-quay-ve-sd.bin` + `quay-ve-sd.img` or `flash-quay-ve.bin` | 15565 | `DemoViewer.log` |

For the right-hand viewer the launcher uses the SD firmware when both SD files exist in `.adsync-local`. Otherwise it uses the original LittleFS image. Stop the launcher before switching files. Keep the original flash for rollback. The SD firmware uses the same device identity, while its FAT32 card stores the schedule, pending events and media cache. The demo card is 128 MiB. See [ESP32 media preparation](AdSync-Esp32/README.md#chuyển-đổi-video-mp4-sang-mjpeg) for encoding settings.

Keep each device's flash and card images private and outside Maven's `target` directory. The images contain distinct credentials, schedules and cached media. Use a separately provisioned device for the second image. If it is absent, the launcher warns and opens only the main viewer. To change the labels after renaming devices, edit `$boards` in `scripts/adsync-local.ps1`.

Run `start-adsync.bat` again to restore the window layout or restart a missing QEMU/viewer pair. The other device keeps playing. Press F11 in a viewer for full-screen playback and Escape to return. Run `stop-adsync.bat` to stop both pairs and the launcher-managed services. It preserves both flash images and Docker volumes.

If Windows reuses an old Vite process ID, rerun `start-adsync.bat`. When port 5180 is free, the launcher checks the dashboard's Vite development locks against the Windows process creation time. It removes a stale lock only when the process started later than the recorded owner. It leaves running processes and unverifiable locks alone.

The app uses the `adsync-system` Docker Compose project by default. Set `COMPOSE_PROJECT_NAME` in its `.env` to match an existing installation that uses a different project name. Closing the app stops the backend it started and leaves Compose services and data available. Startup diagnostics are in `%APPDATA%\Adsync\launcher.log`. Set `ADSYNC_DESKTOP_HOME` before opening the executable to use a different configuration and log directory.

## Run the frontend

With Node.js 24, open a separate terminal at the repository root and run:

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

Open `http://localhost:5180`. During development, Vite forwards API and Simulator requests to Spring Boot on port `8083`. In `frontend/`, run `npm.cmd run build` to type-check the source and build the frontend to `dist/`. On macOS or Linux, use `npm` in place of `npm.cmd`.

With the backend running, sign in through the web app using the configured admin account. The media library supports filename search, type and status filters, pagination, and metadata details. Administrators can view the full library and its uploaders. Sign in as a `USER` to upload and browse your own files. Use **Tài khoản** to see the current profile or sign out. The remember option keeps the session when reloading the current tab. Signing out clears the saved session in that tab.

Open **Thiết bị** to manage the device workflow and open **Simulator 1** or **Simulator 2**. Administrators use **Thêm thiết bị**, **Gán thiết bị** and **Cấp token** in the catalog. Users see the devices assigned to them in **Thiết bị của tôi**. On an online device, choose **Phát**, select a ready image or video, and wait for the device acknowledgement.

Open **Nhật ký phát** to browse playback results. Choose a device or enter a range of playback start times, then select **Áp dụng**. Web, desktop, mobile and Simulator display Vietnam time (UTC+7). Form inputs, daily reports and AI scheduling use the same time zone regardless of the device settings. API timestamps remain in UTC. Playback logs follow the signed-in account's device permissions.

**Tổng quan** shows the device count and recent playback. Open **Thiết bị** for individual connection statuses. **Báo cáo** counts recorded playback starts for today, the last 7 days, or the last 30 days, with an optional device filter.

Administrators can open **Tài khoản** and select **Tạo tài khoản người dùng**, then assign a device from **Thiết bị**. Sign in as that user to create a campaign and choose its target devices. Open **Lịch phát**, select **Tạo lịch bằng Timefold**, choose campaigns and a time window, and review the draft. Select **Duyệt lịch**, choose **Gửi lịch đến thiết bị**, and confirm the action. The **Xác nhận từ thiết bị** section shows each command's ACK status. For an existing published version, select **Xem lệnh đã gửi** to recover its command list.

Select multiple campaigns from the same account to schedule them in one draft. Timefold prevents time overlaps on each device and allows different devices to play at the same time. In **Lượt phát theo thiết bị**, select **Phát đồng thời** to review entries whose planned times overlap another device's entries.

As a `USER`, open **Playlist** to create playlists, add your own ready media, and remove items. Reorder by dragging the handle or using the up and down buttons, then select **Lưu thứ tự** to save the new order. In the playlist details, choose **Sửa playlist** to edit the name and description or **Xóa playlist** to confirm deletion.

## AI workflows

Open **AdSync AI** and choose the workflow tab. Each completed step streams its AI commentary in the work area. Select a detail label to open the underlying data. Open or delete sessions for any of the three workflows in **Lịch sử phiên**.

1. **AI-assisted scheduling.** As a `USER`, choose **Lập lịch phát**, enter a Vietnamese request, and confirm the campaign and time window. Timefold creates a draft and the explanation streams in the same session. Reopen an analysis to confirm it later, or open its draft to review, approve, and confirm publication. Saved versions are also available from **Lịch phát**.
2. **AI operations summary.** Choose **Tóm tắt vận hành** and select **Chạy tóm tắt**. The report streams device status, schedule ACK, and playback activity for the previous 24 hours. Administrators see system-wide totals, and users see totals for their assigned devices.
3. **AI campaign playback reconciliation.** As a `USER`, choose **Đối soát lượt phát** and open **Chọn chiến dịch và kỳ đối soát**. Compare planned plays from acknowledged schedules and recorded completed plays per device. Open **Lượt hoàn tất** to see what remains toward the campaign target.

Spring Boot controls each workflow, checks account permissions, and calculates metrics. Local Ollama handles language input and explains the results.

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
