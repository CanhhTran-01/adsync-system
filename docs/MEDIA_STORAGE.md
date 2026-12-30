# AdSync Media Storage and Device Cache

## 1. Decisions

- Object storage: MinIO, private S3-compatible bucket.
- Bucket: `adsync-media`.
- PostgreSQL stores metadata and object keys only.
- Spring Boot handles upload for MVP using streaming.
- FFmpeg probes media and generates thumbnails.
- SHA-256 is calculated by Backend and verified by Simulator.
- Device downloads use authenticated URL issuance / short-lived presigned GET URLs.
- MQTT sends commands and metadata only; media bytes travel over HTTP/HTTPS.
- Device Simulator uses **local filesystem cache only**. No SQLite.

## 2. Object key convention

Suggested keys:

```text
originals/images/{yyyy}/{MM}/{mediaUuid}.{ext}
originals/videos/{yyyy}/{MM}/{mediaUuid}.{ext}
originals/audios/{yyyy}/{MM}/{mediaUuid}.{ext}

thumbnails/images/{yyyy}/{MM}/{mediaUuid}.jpg
thumbnails/videos/{yyyy}/{MM}/{mediaUuid}.jpg
thumbnails/audios/{yyyy}/{MM}/{mediaUuid}.jpg
```

Temporary upload objects, if needed, belong under a controlled temporary prefix and must be cleaned up. Do not use the original filename as the object key. Keep the original filename in `media_assets.original_name`.

Do not expose the bucket publicly. Do not store full or presigned URLs in PostgreSQL; store `storage_key` and generate URLs when needed.

## 3. Upload flow

```mermaid
sequenceDiagram
    participant Client
    participant API as Spring Boot
    participant Store as MinIO
    participant FF as FFmpeg
    participant DB as PostgreSQL

    Client->>API: multipart upload (file)
    API->>API: validate signature and stream to disk while hashing
    API->>DB: persist UPLOADING
    API->>Store: stream original object
    API->>DB: persist PROCESSING
    API->>FF: probe and create thumbnail
    FF-->>API: duration/dimensions/thumbnail
    API->>Store: store thumbnail for image/video
    API->>DB: persist metadata and READY state
    API-->>Client: 201 with media metadata
```

The backend processes media synchronously. The default limits are 50 MB per file and 51 MB per multipart request. The allowlist is JPEG (`.jpg` or `.jpeg`), PNG, MP4 with a video track and a supported MP4 container brand, raw MJPEG (`.mjpeg`), MP3 and RIFF WAV. Audio metadata includes duration. Images and videos provide dimensions and a JPEG thumbnail bounded by 640 × 640. JPEG keys use the `.jpg` extension. Each FFprobe or FFmpeg process has a 30-second timeout.

Raw MJPEG for ESP32 consists of consecutive baseline JPEG frames and ends with the JPEG end marker `FF D9`. The backend checks this marker during staging. FFprobe must report the MJPEG Baseline profile, at least two decoded frames and an equal packet count. Store the original bytes as `video/mjpeg` and generate a separate JPEG thumbnail from the first frame.

The AdSync converter inserts a JPEG COM segment immediately after the first SOI marker. The first 19 bytes are `FF D8 FF FE 00 0F` followed by ASCII `ADSYNC-FPS=30` for 30 fps. Use exactly two decimal digits from `01` through `60`. The backend, firmware and browser Simulator reject malformed AdSync rates and assume 10 fps for untagged streams. The backend divides the decoded frame count by this rate and rounds up to whole seconds. Regenerate clips from the original video to increase motion detail. Changing the tag alone changes playback speed.

The Simulator identifies raw MJPEG by the JPEG signature in verified `VIDEO` files, including cached files without a MIME type or extension. It indexes frame offsets and decodes individual frames to Canvas. Scheduled playback uses the entry start time to skip elapsed frames. Manual playback repeats from the same file. Both modes use the same silent MJPEG bytes as ESP32.

### Validation

- Enforce maximum file size through application and reverse-proxy/container configuration.
- Allowlist supported image, video, and audio formats.
- Validate actual content/signature where practical; client MIME type is not authoritative.
- Validate extension consistency.
- Reject empty/corrupt files and unsupported codecs where feasible.
- Avoid path traversal by never using client filename as a filesystem/object path.
- Compute SHA-256 on the server.
- Set explicit FFmpeg execution timeout and resource limits.
- Do not interpolate untrusted input into shell commands. Invoke FFmpeg with a safe process API and argument list.

### Failure handling

After creating the database row, any upload or processing failure triggers a best-effort delete of original and thumbnail objects whose writes were attempted, then a best-effort update to `FAILED`. The backend logs cleanup failures and removes its temporary files when the request ends. A backend process stop or a storage/database outage during cleanup can leave objects or rows that require operator cleanup.

## 4. Media processing states

```text
UPLOADING -> PROCESSING -> READY
     |             |
     +-----------> FAILED
```

Only `READY` media can be added to playlists and scheduled. Media rejected before staging completes creates no database row.

## 5. Metadata

`media_assets` should include:
- UUID ID
- original filename
- object key
- thumbnail object key
- media type (`IMAGE`, `VIDEO`, `AUDIO`)
- MIME type and extension
- file size in bytes
- duration in seconds (nullable)
- width and height (nullable)
- SHA-256 checksum
- processing status
- uploader and timestamps

Use `BIGINT` for file size. Store duration with sufficient precision if fractional durations matter; the initial MVP may use integer seconds.

## 6. Device Simulator filesystem

Suggested layout:

```text
device-simulator/
├── data/
│   ├── media/
│   │   ├── images/
│   │   ├── videos/
│   │   └── audios/
│   ├── temp/
│   ├── playback/
│   └── logs/
├── config/
│   └── device-config.json
└── src/
```

- `data/media`: fully downloaded and verified media files.
- `data/temp`: in-progress downloads.
- `data/playback`: minimal playback state needed for recovery.
- `data/logs`: unsynchronized playback event records.
- `config`: device configuration, not secrets committed to source control.

Persist the `data` directory across Simulator restarts. Store files using media UUIDs, not original filenames.

The browser Simulator uses a per-device directory in the Origin Private File System (OPFS). It streams schedule downloads into temporary files, verifies SHA-256 one file at a time, then promotes verified media using the media UUID and checksum. It replaces the active schedule manifest only after all referenced files are ready. Presigned URLs stay out of the manifest.

## 7. Download and cache flow

1. Simulator receives a command or schedule manifest containing media ID and required checksum.
2. Simulator requests a fresh download URL from Backend using device authentication, or uses a valid short-lived presigned URL.
3. Download to `data/temp/{mediaUuid}.part`.
4. Stream bytes to disk; do not buffer the whole media file in memory.
5. Calculate SHA-256 after download.
6. Compare with the expected checksum.
7. On mismatch, delete the temporary file, report failure, and do not play it.
8. On success, atomically rename/move the file into `data/media/{type}/{mediaUuid}.{ext}` on the same filesystem.
9. Report cache state `READY` to Backend.
10. Acknowledge the command only when the required operation is complete, according to the command's defined semantics.

If a download is interrupted, keep or delete the partial file according to a simple deterministic policy. For MVP, deleting and restarting is acceptable. Do not implement resumable range downloads unless needed.

## 8. Offline playback and synchronization

- Simulator plays only media already verified and present in local cache.
- When network is unavailable, continue using the last successfully received schedule and cached assets.
- The browser Simulator stores each playback event in its own OPFS file with a stable UUID `eventId` and commits file changes atomically.
- It restores queued events when the device session starts and recovers an unfinished event as `INTERRUPTED` using its last saved time.
- When connectivity returns, submit up to 100 events per batch to the authenticated Backend endpoint.
- Backend enforces unique `(device_id, event_id)`; Simulator may retry the same event safely.
- Remove files after `200 OK` confirms the complete batch through its `inserted` and `duplicates` counts.
- The Backend's `device_media_cache` table records the latest known cache status; it is a report, not direct inspection of the device filesystem.

## 9. HTTP Range and download strategy

For the MVP, Simulator downloads complete files for local playback. HTTP Range support is not mandatory unless the implementation streams directly from object storage or requires seeking before full download.

Presigned GET URLs should:
- Be short-lived but long enough for expected downloads.
- Be generated on demand.
- Never be persisted in database.
- Be refreshed when expired.
- Avoid being written to logs.

## 10. Retention and cleanup

- Provide a basic cleanup path for failed temporary uploads and orphaned MinIO objects.
- Do not delete media referenced by playlist items or schedules/campaigns without a defined lifecycle rule.
- Cache eviction policy can be simple for MVP: do not automatically evict media needed by the active/published schedule. Advanced LRU and quota management are out of scope.
- Do not add media versioning or a full video editor in the MVP.

## 11. Acceptance criteria

- Upload image/video/audio within configured limits.
- Invalid or corrupt media is rejected or marked failed.
- Original file is stored in private MinIO.
- Metadata, checksum, and processing state are stored in PostgreSQL.
- Thumbnail is generated for supported media.
- Simulator downloads over HTTP, verifies SHA-256, and stores locally.
- Simulator can play cached content while disconnected.
- Playback events survive restart and synchronize after reconnect without duplicates.
