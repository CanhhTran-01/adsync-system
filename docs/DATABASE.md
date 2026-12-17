# AdSync Database Design

## 1. Database decisions

- Database: PostgreSQL.
- Vector extension: pgvector in the same database, available for deferred vector search.
- Baseline: **16 business tables**.
- Primary keys: UUID.
- Migrations: Flyway only.
- Hibernate schema mode: `validate` or `none`; never `update`.
- Timestamps: UTC, preferably represented consistently with `timestamptz` / Java `Instant`.
- Media binaries live in MinIO, never in PostgreSQL.
- Presigned URLs are temporary and must not be persisted.

This document records the 16-table planning baseline. Confirm exact column types, nullability, FK actions, and indexes during implementation. The three AI workflows read existing business data through authorized module services. The operations summary and campaign reconciliation use one table from the AI baseline to keep completed reports in account-scoped history.

## 2. Table ownership

| # | Table | Owning module | Purpose |
|---:|---|---|---|
| 1 | `users` | Identity | Accounts and roles |
| 2 | `devices` | Device | Device identity, heartbeat and status |
| 3 | `media_assets` | Content | Media metadata and storage keys |
| 4 | `playlists` | Content | Playlists |
| 5 | `playlist_items` | Content | Media membership and order |
| 6 | `campaigns` | Campaign | Campaign owner, dates, priority and play target |
| 7 | `campaign_devices` | Campaign | Target devices for campaigns |
| 8 | `schedule_versions` | Scheduling | Versioned schedule plans |
| 9 | `schedule_entries` | Scheduling | Planned playback entries |
| 10 | `device_commands` | Device | MQTT commands, ACK and retry state |
| 11 | `playback_logs` | Device | Playback events and idempotency |
| 12 | `knowledge_documents` | AI | Reserved for future knowledge documents |
| 13 | `knowledge_chunks` | AI | Reserved for future text chunks and embeddings |
| 14 | `ai_conversations` | AI | Saved sessions for the three AI workflows |
| 15 | `ai_messages` | AI | Reserved for future conversation messages |
| 16 | `device_media_cache` | Device | Per-device media cache state |

## 3. Key relationships

The AI relationships involving messages and knowledge describe the reserved tables.

```mermaid
erDiagram
    USERS ||--o{ MEDIA_ASSETS : uploads
    USERS ||--o{ CAMPAIGNS : owns
    CAMPAIGNS ||--o{ CAMPAIGN_DEVICES : targets
    DEVICES ||--o{ CAMPAIGN_DEVICES : assigned
    PLAYLISTS ||--o{ PLAYLIST_ITEMS : contains
    MEDIA_ASSETS ||--o{ PLAYLIST_ITEMS : referenced
    CAMPAIGNS }o--|| PLAYLISTS : uses
    SCHEDULE_VERSIONS ||--o{ SCHEDULE_ENTRIES : contains
    DEVICES ||--o{ SCHEDULE_ENTRIES : assigned
    DEVICES ||--o{ DEVICE_COMMANDS : receives
    DEVICES ||--o{ PLAYBACK_LOGS : generates
    DEVICES ||--o{ DEVICE_MEDIA_CACHE : caches
    MEDIA_ASSETS ||--o{ DEVICE_MEDIA_CACHE : cached
    USERS ||--o{ AI_CONVERSATIONS : owns
    AI_CONVERSATIONS ||--o{ AI_MESSAGES : contains
    KNOWLEDGE_DOCUMENTS ||--o{ KNOWLEDGE_CHUNKS : split_into
```

The exact campaign-to-playlist cardinality should be confirmed. The MVP proposal assumes a campaign selects one playlist; if the business requirement changes, revise the relationship deliberately.

## 4. Important table fields

The following are recommended minimum fields. Add audit fields and domain-specific columns where needed, but do not add unrelated scope.

### 4.1 Identity

#### `users`
- `id UUID PK`
- `email VARCHAR UNIQUE NOT NULL`
- `password_hash VARCHAR NOT NULL`
- `display_name VARCHAR`
- `role VARCHAR NOT NULL` — `ADMIN` or `USER`
- `enabled BOOLEAN NOT NULL`
- `created_at`, `updated_at`

The `users` migration enforces uniqueness on normalized lowercase email addresses and constrains `role` to `ADMIN` or `USER`. The application stores BCrypt password hashes. The initial admin insert is idempotent by email.

### 4.2 Device

#### `devices`
- `id UUID PK`
- `device_code VARCHAR UNIQUE NOT NULL`
- `name VARCHAR NOT NULL`
- `status VARCHAR NOT NULL` — connection status (`ONLINE`, `OFFLINE`)
- `mqtt_provisioning_status VARCHAR(16) NOT NULL DEFAULT 'NOT_REQUESTED'` — automatic provisioning (`NOT_REQUESTED`, `PENDING`, `PROVISIONED`, `FAILED`)
- `mqtt_provisioned_at TIMESTAMPTZ NULL` — time when the broker account was successfully provisioned
- `mqtt_password_ciphertext BYTEA NULL` — encrypted MQTT password for automatically provisioned devices
- `device_api_token_hash BYTEA UNIQUE NULL` — 32-byte SHA-256 digest for a device API token
- `mqtt_provisioning_attempt_count INTEGER NOT NULL DEFAULT 0` — number of provisioning attempts
- `mqtt_provisioning_next_attempt_at TIMESTAMPTZ NULL` — earliest time for the next attempt
- `last_seen_at TIMESTAMPTZ`
- `last_heartbeat_at TIMESTAMPTZ` (device timestamp used to ignore older or repeated messages)
- `operator_user_id UUID NULL FK users` (assigned USER for device access, playback and campaign targeting)
- `software_version VARCHAR`
- `current_media_asset_id UUID NULL` (optional reference)
- `created_at`, `updated_at`

An administrator creates catalog devices with `OFFLINE` and a null `operator_user_id`. The administrator assigns an unassigned device to an active `USER`. One conditional update sets `operator_user_id` and queues MQTT provisioning. The migration preserves approved assignments and their credentials, makes old pending or rejected devices unassigned, and removes the approval columns.

New catalog devices start with MQTT provisioning status `NOT_REQUESTED`. The eligibility constraint requires an assigned operator for the `PENDING`, `PROVISIONED` and `FAILED` MQTT states. Only `PROVISIONED` records have `mqtt_provisioned_at`. The ciphertext column starts as NULL and holds the encrypted password after the backend generates it for provisioning. Mosquitto keeps its password verifier and topic permissions.

The API token hash is NULL until a device token is issued. Each non-NULL digest identifies a single device. Issuance writes the new 32-byte digest to the device row in one update. For a valid digest, the update returns one if the device exists and zero otherwise. The token lookup returns the UUID matching the current digest, including for unassigned devices.

The provisioning batch query returns a bounded list of assigned devices with MQTT status `PENDING`. It includes devices whose next attempt time is NULL or at or before the current processing time and orders by `updated_at` and device UUID.

Existing devices and new rows start with zero provisioning attempts and a NULL next attempt time. For a `PENDING` device, NULL means the worker can attempt provisioning immediately. A timestamp allows the worker to delay the next attempt.

The worker can claim a due attempt with a single update that increments the count and sets the next attempt time. The update requires a count below the attempt limit and a new attempt time after the current processing time. It returns one if the attempt was claimed or zero if the row is no longer eligible.

The repository writes a non-empty ciphertext only when the device still meets these provisioning conditions and the credential column is NULL. It checks and writes in a single update. The update count is one when the ciphertext is written and zero when no row qualifies. The provisioning lookup returns the saved ciphertext only for eligible devices that still have MQTT status `PENDING`, so a retry can use the password from the first attempt.

After broker confirmation, the repository can mark a pending device with stored ciphertext as `PROVISIONED` and set `mqtt_provisioned_at` in the same update. The update count is one for a successful transition and zero on subsequent calls, preserving the first recorded provisioning time.

The device configuration lookup returns the non-empty ciphertext for an assigned device only after its MQTT status is `PROVISIONED`. The password service decrypts that value against the UUID of the requested device.

When the worker ends provisioning with a failure, the repository can transition an eligible device from `PENDING` to `FAILED` and set `updated_at`. The transition preserves any saved ciphertext and returns one. Calls for devices outside `PENDING` return zero.

A due device that has consumed its attempt budget is marked `FAILED` without claiming another attempt. Both terminal outcomes clear the next attempt time and retain the attempt count.

#### `device_commands`
- `id UUID PK` (or use `command_id` as the primary key)
- `command_id UUID UNIQUE NOT NULL`
- `device_id UUID FK NOT NULL`
- `command_type VARCHAR NOT NULL`
- `payload JSONB NOT NULL`
- `status VARCHAR NOT NULL`
- `attempt_count INTEGER NOT NULL DEFAULT 0`
- `next_attempt_at TIMESTAMPTZ` (dispatcher retries under a row lock)
- `expires_at TIMESTAMPTZ`
- `sent_at`, `acknowledged_at`, `created_at`, `updated_at`
- `last_error TEXT NULL`

The `PLAY` payload stores the media UUID. `PUBLISH_SCHEDULE` stores the version UUID and per-device entry metadata in the same JSONB column. Download URLs are signed when sending each attempt. The device API derives offline status from the receipt time of the last accepted heartbeat.

#### `playback_logs`
- `id UUID PK`
- `event_id UUID NOT NULL` is the stable UUID generated by the device for one playback event.
- `device_id UUID FK NOT NULL`
- `media_asset_id UUID FK NULL`, `campaign_id UUID FK NULL`, and `schedule_entry_id UUID FK NULL`. Deleting a referenced item clears its reference and preserves the playback log.
- `started_at TIMESTAMPTZ NOT NULL` and `ended_at TIMESTAMPTZ NOT NULL` record the start and end of the playback attempt. An immediate failure can have matching timestamps.
- `result VARCHAR(32) NOT NULL` must be nonblank.
- `received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP` records when PostgreSQL received the event.
- Unique constraint: `(device_id, event_id)`.
- The index on `(device_id, started_at DESC, id DESC)` supports chronological reads with a stable order for matching times.
- The index on `(started_at DESC, id DESC)` supports the same order when listing logs across devices.

#### `device_media_cache`
- `id UUID PK`
- `device_id UUID FK NOT NULL`
- `media_asset_id UUID FK NOT NULL`
- `cache_status VARCHAR NOT NULL` — `PENDING`, `DOWNLOADING`, `READY`, `FAILED`
- `checksum_verified BOOLEAN NOT NULL DEFAULT FALSE`
- `file_size BIGINT`
- `downloaded_at TIMESTAMPTZ`
- `last_accessed_at TIMESTAMPTZ`
- Unique constraint: `(device_id, media_asset_id)`.

### 4.3 Content

#### `media_assets`
- `id UUID PK`
- `original_name VARCHAR NOT NULL`
- `storage_key VARCHAR UNIQUE NOT NULL`
- `thumbnail_key VARCHAR NULL`
- `media_type VARCHAR NOT NULL` — `IMAGE`, `VIDEO`, `AUDIO`
- `mime_type VARCHAR NOT NULL`
- `file_extension VARCHAR`
- `file_size BIGINT NOT NULL`
- `duration_seconds INTEGER NULL`
- `width INTEGER NULL`
- `height INTEGER NULL`
- `checksum VARCHAR(64) NOT NULL` — SHA-256 hex
- `processing_status VARCHAR NOT NULL` — `UPLOADING`, `PROCESSING`, `READY`, `FAILED`
- `created_by UUID NOT NULL FK users(id)`
- `created_at`, `updated_at`

The media migration requires positive file sizes and optional dimensions/durations, validates the SHA-256 hex format, and requires type-specific metadata in `READY` rows. It indexes creation order and media type/status.

`created_by` identifies the media owner. A user can read only their own media. An administrator can read all media metadata.

#### `playlists`
- `id UUID PK`
- `name VARCHAR NOT NULL`
- `description TEXT`
- `created_by UUID NOT NULL FK users(id)`
- `created_at`, `updated_at`

Playlist ownership uses `created_by`. Existing campaign foreign keys remain in place, including campaigns that already reference administrator-created playlists.

#### `playlist_items`
- `id UUID PK`
- `playlist_id UUID FK NOT NULL`
- `media_asset_id UUID FK NOT NULL`
- `position INTEGER NOT NULL` — starts at 1
- `created_at`
- The unique constraint on `(playlist_id, position)` is checked at commit so items can swap positions within one transaction.
- The backend locks the playlist row for item changes and keeps positions contiguous.
- The JPA association runs from the item to its playlist. The item stores the media asset UUID, and the detail query joins media metadata by that UUID.

### 4.4 Campaign

#### `campaigns`
- `id UUID PK`
- `owner_user_id UUID NOT NULL FK users (id)` (the authenticated `USER` who creates the campaign)
- `playlist_id UUID FK NOT NULL` (MVP assumption: one playlist per campaign)
- `name VARCHAR(255) NOT NULL` with a check against blank names
- `description TEXT`
- `start_at TIMESTAMPTZ NOT NULL`
- `end_at TIMESTAMPTZ NOT NULL`
- `priority INTEGER NOT NULL`
- `target_play_count BIGINT NULL` with a nonnegative value when set
- `status VARCHAR(16) NOT NULL` with `DRAFT` as the current supported status
- `created_at`, `updated_at` as `TIMESTAMPTZ NOT NULL`
- Check: `end_at > start_at`.
- Indexes cover `owner_user_id, created_at DESC, id DESC` and `playlist_id`.

#### `campaign_devices`
- `id UUID PK`
- `campaign_id UUID NOT NULL FK campaigns (id) ON DELETE CASCADE`
- `device_id UUID NOT NULL FK devices (id)`
- Unique constraint: `(campaign_id, device_id)`.
- Index on `device_id`.
- A target device must be assigned to the campaign owner.
- The backend locks the campaign row before replacing targets in one transaction. Existing target rows are retained when their device stays in the set. The campaign timestamp changes when the set changes.

### 4.5 Scheduling

#### `schedule_versions`
- `id UUID PK`
- `version_number INTEGER NOT NULL` is allocated from the PostgreSQL `schedule_version_number_seq` sequence. A rolled-back draft can leave a gap in version numbers.
- `status VARCHAR NOT NULL` — `DRAFT`, `APPROVED`, `PUBLISHED`, `SUPERSEDED`
- `solver_score VARCHAR NULL`
- `created_by UUID FK`
- `created_at`, `approved_at`, `published_at`
- Publishing locks the version row and writes `published_at` in the same transaction as the per-device `device_commands` inserts. A repeat request for a published version finds the saved command IDs by the version UUID in the commands' JSONB payload.
- Optional `planning_parameters JSONB` if needed for reproducibility.
- The index on `(created_by, created_at DESC, id DESC)` supports listing the user's schedule versions newest first.

#### `schedule_entries`
- `id UUID PK`
- `schedule_version_id UUID FK NOT NULL`
- `device_id UUID FK NOT NULL`
- `campaign_id UUID FK NOT NULL`
- `playlist_id UUID FK NOT NULL`
- `media_asset_id UUID FK NOT NULL`
- `start_at TIMESTAMPTZ NOT NULL`
- `end_at TIMESTAMPTZ NOT NULL`
- `status VARCHAR NOT NULL` starts as `PLANNED` for entries saved in a draft.
- Check: `end_at > start_at`.
- A GiST exclusion constraint with `btree_gist` prevents overlapping entries for the same schedule version and device. The interval includes its start and excludes its end, so adjacent entries can share a boundary.
- The index on `(schedule_version_id, device_id, start_at)` supports chronological lookups by version and device.
- The index on `(campaign_id, schedule_version_id)` supports finding schedule versions when deleting a campaign. Campaign deletion locks the campaign and its referencing schedule versions before removing draft entries.

### 4.6 AI tables

The [MVP AI workflows](ARCHITECTURE.md#32-ai-workflows) use schedule, campaign, device, command, and playback data through the owning modules. The knowledge and message tables remain part of the planning baseline.

#### `knowledge_documents`
- `id UUID PK`
- `title VARCHAR NOT NULL`
- `source_name VARCHAR`
- `content_hash VARCHAR`
- `status VARCHAR NOT NULL`
- `created_at`, `updated_at`

#### `knowledge_chunks`
- `id UUID PK`
- `document_id UUID FK NOT NULL`
- `chunk_index INTEGER NOT NULL`
- `content TEXT NOT NULL`
- `embedding VECTOR(n)` where `n` must match the selected Ollama embedding model
- `created_at`
- Unique constraint: `(document_id, chunk_index)`.

Do not hardcode an embedding dimension until the embedding model is selected. The migration must use the correct dimension for that model.

#### `ai_conversations`
- `id UUID PK`
- `user_id UUID FK NOT NULL` — the account that started the report
- `owner_role VARCHAR NOT NULL` — the role used to authorize evidence for the report
- `report_type VARCHAR NOT NULL` — scheduling, operations summary or campaign reconciliation
- `title VARCHAR NULL` — campaign name at the time of the reconciliation, when applicable
- `period_start_at`, `period_end_at TIMESTAMPTZ NOT NULL` — activity window for reports or the analysis run for scheduling
- `report JSONB NOT NULL` — structured results, full explanations rendered in workflow order, and the user's request or note
- `created_at TIMESTAMPTZ NOT NULL`

The index by owner, role, report type and creation time supports paginated history. One row preserves the workflow seen by the user. A scheduling row starts after analysis and is updated with the confirmed inputs, draft reference, Timefold results and explanation. Confirmed playback times are stored in the scheduling payload.

#### `ai_messages`
- `id UUID PK`
- `conversation_id UUID FK NOT NULL`
- `role VARCHAR NOT NULL`
- `content TEXT NOT NULL`
- `tool_name VARCHAR NULL`
- `created_at`

## 5. Constraints and indexes

Required or strongly recommended:

- Unique `users.email`.
- Unique `devices.device_code`.
- Unique `(playlist_id, position)`.
- Unique `(campaign_id, device_id)`.
- Unique `device_commands.command_id`.
- Unique `(device_id, event_id)` for playback idempotency.
- Unique `(device_id, media_asset_id)` for cache records.
- For reserved knowledge tables if implemented, unique `(document_id, chunk_index)`.
- Check campaign and schedule entry time ranges.
- Prevent overlapping schedule entries for the same device within the same schedule version. Application validation is mandatory; consider a PostgreSQL exclusion constraint if the chosen schema/range design supports it.
- Index common filters: device status/last_seen, campaign status/date, schedule version/device/time, playback device/received time, media type/status, command device/status.
- For future vector search, select the embedding dimension and distance metric before adding a vector index.

## 6. Ownership and cross-module access

A module owns its tables and persistence adapters. Other modules must use its public application services. Foreign keys can cross module table boundaries to enforce referential integrity, but code must not bypass module boundaries by importing another module's JPA entity or repository.

## 7. Migration strategy

Name each new Flyway migration `V<timestamp>__<mo_ta>.sql`. Use a unique timestamp in `yyyyMMddHHmm` format, as in `V202612131430__create_identity_and_device.sql`.

The initial migration enables the `vector` extension. The Compose PostgreSQL image supplies the extension binaries, and Flyway installs the extension in the application database during startup.

Suggested sequence for the business schema:

1. `V<timestamp>__create_identity_and_device.sql`
2. `V<timestamp>__create_content_tables.sql`
3. `V<timestamp>__create_campaign_tables.sql`
4. `V<timestamp>__create_scheduling_tables.sql`
5. `V<timestamp>__create_device_operation_tables.sql`
6. `V<timestamp>__add_indexes_and_constraints.sql`

The exact order may be adjusted to satisfy foreign-key dependencies. Do not modify an already-applied migration; create a new migration.

## 8. Scope guard

The baseline is 16 tables. Do not add separate tables for roles, permissions, upload sessions, media versions, device groups, audit trail, or refresh tokens unless a demonstrated MVP requirement makes them necessary. For the demo, keep role handling simple and avoid overengineering.
