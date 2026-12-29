# AdSync MQTT Protocol

## 1. Purpose and MVP assumptions

MQTT is used for device commands, acknowledgements, heartbeat, status, and playback event notification. Large media files are transferred over HTTP/HTTPS, never through MQTT.

MVP:
- Broker: Mosquitto.
- Protocol: MQTT v3.1.1.
- Client: Eclipse Paho in Backend and Simulator. The browser Simulator uses MQTT over WebSocket on `127.0.0.1:9002` by default, with the same credentials, topics and QoS as the MQTT/TCP listener.
- QoS: 1 for commands and acknowledgements; choose QoS 0 or 1 for telemetry based on the reliability required by the demo. Playback events must also be persisted locally and synchronized over HTTP.
- Application-level idempotency is mandatory because QoS 1 is at-least-once delivery.

## 2. Topic convention

Use lowercase, stable topics:

```text
adsync/devices/{deviceId}/commands
adsync/devices/{deviceId}/acknowledgements
adsync/devices/{deviceId}/heartbeat
adsync/devices/{deviceId}/status
adsync/devices/{deviceId}/playback
```

Backend subscribes to device-originated topics. A device subscribes only to its own `commands` topic and publishes only to its own telemetry/acknowledgement topics.

Configure broker ACLs to prevent a device from subscribing to or publishing to another device's topics.

The backend and browser Simulator implement `heartbeat`, `commands` (`PLAY` and `PUBLISH_SCHEDULE`) and `acknowledgements`. Use the device UUID as the device's MQTT username. The backend uses `adsync-backend`. The default Docker Compose configuration uses the broker password file, as described in the README. The Dynamic Security development override initializes `adsync-backend` for application topics and `adsync-provisioner` for the broker control API. Send heartbeat and ACK messages without the retain flag.

The Java provisioning client connects to the local broker as `adsync-provisioner` and creates the `device-<deviceId>` role before sending `createClient` to `$CONTROL/dynamic-security/v1`. The role allows publishing heartbeat and acknowledgements and subscribing to and receiving commands. Each permission uses a topic with the device's exact UUID. If the role already exists, the client reads it with `getRole` and verifies all four permissions before assigning it to the account. The client subscribes to the response topic before publishing and matches the reply by command and correlation ID. A broker rejection is distinguishable from a timeout or a connection error.

### Automatic provisioning and credential delivery

The backend encrypts device passwords with AES-256-GCM. The binary format starts with a random 12-byte nonce, followed by the ciphertext and a 16-byte authentication tag. The device UUID is authenticated as associated data. Set `ADSYNC_MQTT_CREDENTIAL_KEY` to 32 bytes encoded in Base64 and keep the same key across restarts.

An administrator's first assignment of a device queues its MQTT account for provisioning. With `ADSYNC_MQTT_PROVISIONING_ENABLED=true`, the backend selects up to 10 due devices per batch and waits five seconds before starting the next batch.

Provisioning for one device claims and commits a due attempt before preparing its password or contacting Mosquitto. The claim allows up to three attempts and sets the earliest next attempt to 60 seconds later. The password service reads the existing ciphertext or generates and saves its ciphertext in a separate transaction. If another writer saves a password first, the service reads and decrypts that password. After the password transaction commits, provisioning locks the device row while checking that it is still pending, contacting Mosquitto and recording the result.

If Mosquitto reports that the account already exists, the backend checks the role's ACLs and uses `getClient` to verify that the account is enabled, has only the expected device role and belongs to no groups. It then tests an MQTT login using the saved password while the device is still pending. Successful creation or verification marks the device `PROVISIONED`. A confirmed credential or permission mismatch marks it `FAILED`. Timeouts, connection errors and inconclusive broker replies leave the device `PENDING` so the worker can retry with the saved password. If the last attempt remains unresolved when the next check becomes due, provisioning marks the device `FAILED` without opening another broker connection.

An administrator issues or replaces a device token with `POST /api/v1/devices/{deviceId}/api-token` using their AdSync access token. The request has no body. The response is `201 Created` with `deviceId`, `token` and the header `Cache-Control: no-store`. The token is 32 random bytes encoded as unpadded Base64URL. The backend returns it only after saving the SHA-256 digest in `devices.device_api_token_hash`. Each successful request replaces the previous digest. The device or Simulator must use the new token for its next authenticated API request. The token authenticates HTTP requests. Mosquitto uses the device's separate MQTT credentials.

The administrator configures the device or Simulator with this token. The device calls `GET /api/v1/device/mqtt-config` with `Authorization: Bearer <device-token>`. The configuration service resolves its UUID by hashing the token and matching its digest. Missing, malformed or unknown device tokens produce `401 INVALID_DEVICE_API_TOKEN` and a Bearer challenge.

After provisioning, the endpoint returns `200 OK` with `deviceId`, `username` and `password` for that device and the header `Cache-Control: no-store`. The MQTT username is the device UUID. A valid token without an available MQTT password produces `409 DEVICE_MQTT_CONFIGURATION_NOT_READY`. The device connects, then sends heartbeat so its assigned operator can see that it is online. The device listing and detail APIs return `mqttProvisioningStatus` to administrators. Logs contain only operational metadata.

Use the device token with `GET /api/v1/device/assignment` to read `assignmentVersion` and `assigned`. Releasing a device advances the version and preserves a provisioned MQTT account. The Simulator checks assignment before restoring a schedule, before processing a command, and every five seconds while connected to the API. When it detects a release, it stops playback and starts a new session. A Simulator offline during the release learns of it when it can reach the API again.

## 3. Command envelope

Example:

```json
{
  "commandId": "5b3f8b0a-2c2a-4f47-9cc2-6c5b0fefc201",
  "deviceId": "a0b1c2d3-e4f5-4678-9012-3456789abcde",
  "type": "PUBLISH_SCHEDULE",
  "issuedAt": "2026-12-13T10:00:00Z",
  "expiresAt": "2026-12-13T10:02:00Z",
  "payload": {
    "scheduleVersionId": "b1c2d3e4-f567-4890-8123-456789abcdef",
    "entries": []
  }
}
```

Required fields:
- `commandId`: UUID, unique and stable across retries.
- `deviceId`: target device UUID.
- `assignmentVersion`: assignment version when the command was created. Devices apply a command only if assigned and the version matches their current assignment.
- `type`: supported command type.
- `issuedAt`: UTC timestamp.
- `expiresAt`: optional expiry.
- `payload`: command-specific object.

Supported MVP command types:
- `PLAY`
- `STOP`
- `CHANGE_MEDIA`
- `PUBLISH_SCHEDULE`

Payload schemas must be documented and versioned as implementation stabilizes. Consider adding `schemaVersion` to the envelope before external devices are supported.

## 4. Command payload examples

### PLAY

```json
{
  "mediaId": "uuid",
  "downloadUrl": "https://minio.example/presigned-url",
  "checksumSha256": "hex-sha256",
  "mediaType": "VIDEO"
}
```

### STOP

```json
{
  "reason": "ADMIN_COMMAND"
}
```

### CHANGE_MEDIA

```json
{
  "mediaId": "uuid",
  "downloadUrl": "https://minio.example/presigned-url",
  "checksumSha256": "hex-sha256",
  "mediaType": "IMAGE"
}
```

### PUBLISH_SCHEDULE

```json
{
  "scheduleVersionId": "uuid",
  "entries": [
    {
      "entryId": "uuid",
      "mediaId": "uuid",
      "campaignId": "uuid",
      "startAt": "2026-12-13T10:00:00Z",
      "endAt": "2026-12-13T10:01:00Z",
      "downloadUrl": "https://minio.example/presigned-url",
      "checksumSha256": "hex-sha256",
      "mediaType": "VIDEO"
    }
  ]
}
```

The backend queues one command per target device with that device's schedule entries. Scheduling supplies the version and entries through `DeviceSchedulePublisher`. Device checks the caller's assignment and media readiness, and queues the command with a two-minute expiry. The broker uses QoS 1. The dispatcher keeps the command ID stable across up to three attempts and signs fresh download URLs for each attempt.

`ADSYNC_MQTT_MAX_SCHEDULE_PAYLOAD_BYTES` defaults to 8192 bytes to match the local Mosquitto configuration. The backend checks the complete encoded JSON message. An oversized command stops with `FAILED` and `lastError: COMMAND_PAYLOAD_TOO_LARGE`. A device-authenticated HTTP manifest can support larger schedules in a later slice.

Presigned URLs are short-lived. If a device reconnects after a URL expires, it must request a fresh download URL over authenticated HTTP.

## 5. Acknowledgement envelope

Example success:

```json
{
  "commandId": "5b3f8b0a-2c2a-4f47-9cc2-6c5b0fefc201",
  "deviceId": "a0b1c2d3-e4f5-4678-9012-3456789abcde",
  "status": "SUCCEEDED",
  "processedAt": "2026-12-13T10:00:03Z",
  "message": null
}
```

Example failure:

```json
{
  "commandId": "5b3f8b0a-2c2a-4f47-9cc2-6c5b0fefc201",
  "deviceId": "a0b1c2d3-e4f5-4678-9012-3456789abcde",
  "status": "FAILED",
  "processedAt": "2026-12-13T10:00:03Z",
  "errorCode": "CHECKSUM_MISMATCH",
  "message": "Downloaded media checksum did not match"
}
```

ACK statuses:
- `RECEIVED` (optional early acknowledgement)
- `SUCCEEDED`
- `FAILED`
- `REJECTED`
- `EXPIRED`

For `PLAY`, use `SUCCEEDED` once playback starts. Retry of a processed `commandId` should return the previous ACK. The backend persists at most one terminal result. It ignores `RECEIVED` for terminal-state purposes and accepts a final ACK only before expiry.

For `PUBLISH_SCHEDULE`, the browser Simulator sends `SUCCEEDED` after committing the active schedule and verifying all referenced media in its local cache. A repeated successful command returns its saved ACK through command expiry, including after reopening the Simulator. The Simulator orders distinct publications by the command's `issuedAt` timestamp and rejects an older publication with `STALE_SCHEDULE`. The active schedule governs playback in each entry's start-inclusive, end-exclusive time window.

Do not treat MQTT protocol PUBACK as the application ACK. The application ACK is a message published by the Simulator after processing the command.

## 6. Heartbeat and status

Heartbeat example:

```json
{
  "deviceId": "a0b1c2d3-e4f5-4678-9012-3456789abcde",
  "sentAt": "2026-12-13T10:00:00Z",
  "softwareVersion": "0.1.0",
  "state": "ONLINE"
}
```

The backend records valid heartbeats for known devices. It derives their online/offline status from `last_seen_at` and the configured heartbeat timeout. Check that the authenticated MQTT identity and topic match the device ID in the payload.

The heartbeat timeout is 45 seconds. Send the current UTC `sentAt` every 10–15 seconds. Messages outside the heartbeat window, further than 30 seconds in the future, or older than the last accepted device timestamp are ignored.

Status may include current media, current schedule version, cache summary, and error state. Keep telemetry payloads small.

## 7. Playback events

The device submits playback events to `POST /api/v1/devices/{deviceId}/playback-events` with its device Bearer token. The request wraps events in an `events` array. Each event includes a stable `eventId`, start/end timestamps, result, and the `assignmentVersion` from playback start. Keep this version when retrying offline events. The device ID comes from the authenticated route. Media, campaign, and schedule entry IDs are optional.

Example:

```json
{
  "eventId": "c2d3e4f5-6789-4012-8345-6789abcdef01",
  "mediaId": "uuid",
  "startedAt": "2026-12-13T10:00:00Z",
  "endedAt": "2026-12-13T10:01:00Z",
  "result": "COMPLETED"
}
```

The backend enforces unique `(device_id, event_id)` and returns counts of newly inserted and duplicate events.

## 8. Command lifecycle, retries, idempotency

Suggested states:

```text
PENDING -> SENT -> ACKNOWLEDGED
                 -> FAILED
                 -> EXPIRED
```

Rules:
1. Persist command before attempting publish.
2. Reuse the same `commandId` for retries.
3. Device records processed command IDs and does not repeat a completed side effect.
4. Backend retries only retryable failures/timeouts, with a bounded attempt count and backoff.
   For manual `PLAY`, send at most three times, waiting 10 seconds and then 20 seconds between attempts. After the last send, keep accepting the final ACK until the original 120-second expiry so a slow media transfer can finish. The same command ID is used throughout.
5. Expired commands are not executed.
6. A late ACK is recorded safely but must not move an already terminal command into an invalid state.
7. A duplicate ACK is harmless.
8. Do not hold a database transaction open while waiting for ACK.

The Device Simulator can keep a small local processed-command file/state for the demo if needed; do not introduce SQLite. The authoritative command history remains in Backend.

## 9. Security

- Use MQTT username/password or per-device credentials for the demo.
- Configure TLS if the environment supports it; for a local-only demo, document when transport is plaintext and do not expose the broker outside the trusted network.
- Apply topic ACLs per device.
- Never use a device UUID alone as authentication.
- Avoid logging presigned URLs or credentials.
- Validate payload size, schema, command expiry, device identity, and command type.

## 10. Demo acceptance

The demo should show:
1. Backend publishes a command.
2. Simulator receives it.
3. Simulator downloads media over HTTP if required.
4. Simulator verifies SHA-256 and atomically installs the file.
5. Simulator publishes application ACK.
6. Backend updates command state.
7. A duplicate command does not repeat the operation.
8. Heartbeat changes device online status.
9. Playback events are synchronized without duplicates after reconnect.
