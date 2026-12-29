# AdSync Backend Architecture

## 1. Product and MVP goal

AdSync is a local-first smart advertising system for managing media, playlists, campaigns, playback devices, and optimized schedules. The backend coordinates business operations, optimizes schedules with Timefold, communicates with devices over MQTT, stores media in MinIO, and uses local Ollama by default for its AI workflows.

The MVP should demonstrate this end-to-end flow:

1. An administrator assigns devices to user accounts. A `USER` uploads media, builds a playlist from their own ready assets, and creates a campaign for that playlist and their assigned devices. An administrator can review media metadata across accounts.
2. The user enters a Vietnamese scheduling request or selects campaigns and a time window in the web client. The AI workflow extracts the requested campaigns and time window for the user to confirm.
3. Scheduling invokes Timefold and saves a valid draft.
4. A user approves the draft.
5. Backend publishes schedule/device commands through MQTT.
6. Device Simulator downloads media over HTTP, verifies checksums, caches files locally, and acknowledges commands.
7. Simulator plays cached content while offline and records playback events.
8. On reconnection, playback events synchronize to Backend without duplicates.
9. The user can request an AI operations summary and reconcile actual playback against a campaign target.

## 2. Architecture style

**Modular Monolith + Package by Feature + lightweight layered architecture.**

There is one Spring Boot deployable and one PostgreSQL database. Business modules are separated by responsibility and dependency rules, not by network boundaries. This avoids microservice deployment and integration overhead while keeping the codebase modular.

Do not create a microservices architecture for the MVP.

## 3. Six business modules

| Module | Owns | Main responsibilities |
|---|---|---|
| `identity` | `users` | Login, JWT, roles, password hashing, authorization |
| `content` | `media_assets`, `playlists`, `playlist_items` | Upload, metadata, MinIO, FFmpeg, playlists |
| `campaign` | `campaigns`, `campaign_devices` | Campaign ownership, lifecycle, and target devices |
| `device` | `devices`, `device_commands`, `playback_logs`, `device_media_cache` | Device lifecycle, MQTT, heartbeat, ACK/retry, playback, cache reports |
| `scheduling` | `schedule_versions`, `schedule_entries` | Timefold planning, constraints, schedule lifecycle |
| `ai` | Workflow orchestration and model integration | Natural-language scheduling, operations summaries, campaign playback reconciliation |

### 3.1 Module responsibilities and boundaries

- `identity` is the only owner of user credentials and roles.
- `content` owns media and playlist behavior. The uploader and playlist creator determine ownership. Users manage their own content. Administrators can read media metadata across accounts.
- `campaign` owns campaign and targeting rules. It takes the campaign owner from the signed-in `USER` account. It references devices and playlists by ID through the public application contracts of `device` and `content`.
- `device` owns all device-facing communication and event ingestion.
- `scheduling` owns schedule calculation and approval/publishing orchestration. It asks `device` to publish, but does not depend on MQTT implementation details.
- `ScheduleInputService` loads the user's campaign, verifies its target assignments, and reads the saved playlist through Content. This preserves playlists linked by existing campaigns. Content keeps playlist order and repeated items, rejects unavailable or non-ready media, and returns the stored duration when present.
- Scheduling embeds Timefold Solver Core. Its planning model holds the target device fixed and chooses a start from the supplied candidates. Hard constraints enforce full playback within the campaign window and prevent overlap on each device. Each unassigned original playlist candidate incurs a soft penalty of one plus its campaign's priority minus the lowest campaign priority in the request. Higher-priority original playbacks therefore cost more to leave unassigned.
- `ScheduleOptimizationService` builds an in-memory plan for an explicit planning window. It creates one candidate playback per playlist item and target device, uses stored durations, and allocates ten seconds to images without a stored duration. For a positive campaign play target it can also add up to 128 repeat candidates for the shortest item, distributed across the campaign's devices and bounded by the overlapping windows. The soft score penalizes the gap between the planned count and the target that the candidates can cover, and penalizes repeat assignments beyond that target. The target applies to the whole draft across the campaign's devices.
- The solver considers a shared one-second grid inside both windows. For a tight window with no valid grid point, it considers the earliest start that fits. It runs for at most ten seconds and can stop after two seconds without improvement or on a perfect score. The result includes scheduled playbacks and the original playlist candidates that remained unassigned.
- `ScheduleDraftService` runs optimization before the write transaction, then persists the `DRAFT` version and all `PLANNED` entries together. The creator comes from the signed-in user. Unassigned playbacks are included in the creation result.
- `ai` calls authorized public application services in `campaign`, `device`, and `scheduling`. Those modules enforce their own business rules and own their data.

### 3.2 AI workflows

1. **AI-assisted scheduling.** A `USER` can request a draft for campaigns they own. Interpret a Vietnamese request and extract the campaign and time window. Resolve the campaign against the user's campaigns and ask for clarification if the request is ambiguous. After the user confirms the input, Scheduling invokes Timefold and saves a draft. AI summarizes the draft. The user approves the draft and explicitly confirms publication.
2. **AI operations summary.** Both `ADMIN` and `USER` can request a summary of device status, schedule acknowledgements, and recorded playback. For `ADMIN`, summarize system-wide operations within the role's read permissions. For `USER`, summarize operations for assigned devices. Run when the user requests a summary and show the period covered.
3. **AI campaign playback reconciliation.** A `USER` can reconcile campaigns they own. Report the campaign target, planned playbacks, completed playbacks, and remaining playbacks toward the target. Explain which devices account for notable differences between planned and completed playback.

`ScheduleRequestParser` interprets the user's text using a reference time in the caller's time zone. When a request ends with one explicit local window such as “ngày mai từ 8h đến 10h”, Spring Boot reads the day and both clocks directly from the request. For other expressions it checks the time phrases supplied by the model against the user's text. The parser verifies proposed campaign names, normalizes timestamps to UTC, and leaves missing or unclear time bounds open for clarification. The resulting names and times are proposals for account-scoped campaign resolution and user confirmation.

Web, desktop and mobile use `Asia/Ho_Chi_Minh` for form input, AI requests, displayed times and day boundaries. The preview labels both this zone and its `Asia/Saigon` alias as “giờ Việt Nam”. API timestamps and device commands still represent UTC instants.

`AiSchedulingPreviewService` checks for a signed-in `USER` before interpreting the request. It resolves the extracted names through `CampaignService.matchOwnedNames`, which queries only campaigns owned by that user. Matching ignores case and preserves accents. Each name returns a unique match, no match, or multiple candidates with their campaign validity windows. An unresolved name, a missing campaign name, or a missing time bound requires clarification before confirmation.

The [scheduling preview endpoint](API_SPECIFICATION.md#91-ai-scheduling-preview) streams step status, the validated preview data, and short explanations of the campaign matches and proposed window. It saves the analysis in an account-scoped session so the web client can resume at the confirmation dialog.

After confirmation, the [scheduling session stream](API_SPECIFICATION.md#92-ai-scheduling-session-draft-and-history) calls the public Scheduling draft service. The draft and its link to the session commit together. AI reads the saved version through Scheduling's account-scoped query service. The provider receives the counts of scheduled entries, campaigns and devices and the stored solver score. A failed explanation can be retried for the same version. The stream confirms when the explanation is saved.

Spring Boot controls the sequence of each workflow, resolves access, and calculates metrics from stored schedules and playback events. The selected chat model performs the language tasks using structured input and authorized results. The [AI API specification](API_SPECIFICATION.md#9-ai-workflows) tracks the planned interactions.

Each interactive workflow has a fixed sequence of business steps. Spring formats the campaign matches and proposed window in the requested time zone after parsing the request. It sends this text and the authorized counts and units in short SSE fragments. Preview formatting needs no additional model call.

For draft explanations, operations and reconciliation, the model selects and streams a reviewed follow-up sentence using the facts and optional note. Spring forwards each fragment as soon as the text so far matches the start of a reviewed sentence. If the reply diverges or ends early, Spring completes the matching sentence locally. With no matching text, it uses the first sentence or a valid numbered selection. Provider failures still produce an error. History stores the concatenated fragments and preserves earlier sessions.

The [operations summary endpoint](API_SPECIFICATION.md#93-ai-operations-summary) uses `DeviceOperationsService` to calculate account-scoped totals inside the Device module. It samples current device status and reports schedule command and playback activity over the previous 24 hours. Each step also saves up to 20 matching records as evidence for its detail popup. The AI module sends only the aggregates and any optional user note to the chat provider. It stores the completed report for account-scoped history and confirms the save over SSE.

The [campaign reconciliation endpoint](API_SPECIFICATION.md#94-ai-campaign-playback-reconciliation) verifies campaign ownership through `CampaignService` first. Device calculates planned plays from immutable published command payloads and completed plays from deduplicated playback logs. Successful ACKs define the observed effective periods of plans on each device. A newer confirmed command replaces the earlier plan, as it does in the Simulator. The AI workflow combines device totals, calculates the remaining campaign target across its validity window, and streams explanations from those results. All three tools use `ai_conversations` for account-scoped history, grouped by workflow.

#### Proposed extension for campaign and schedule drafts

An advertiser has a playlist named **Tết** and two assigned screens named **Sảnh A** and **Sảnh B**. They want to advertise over the weekend. In the current manual flow, they create the campaign, choose a playlist, assign the screens, then select the campaign and time range in **Tạo lịch bằng Timefold**. Timefold calculates the individual playbacks. The proposed AI workflow gathers those inputs in one request and one confirmation screen, then uses the same Timefold optimizer.

> Tạo chiến dịch Tết Vui từ thứ Sáu đến Chủ nhật, dùng playlist Tết, phát trên Sảnh A và Sảnh B mỗi ngày từ 18h đến 21h.

1. The signed-in `USER` enters the request in **Lập lịch phát**. AI extracts the proposed campaign name, validity dates, playlist name, device names and daily playback hours.
2. Spring Boot resolves dates in the user's time zone, checks playlist ownership through Content, and matches approved devices assigned to the account through Device. The preview prompts the user to resolve missing or ambiguous choices.
3. One confirmation screen shows the campaign's Friday–Sunday validity period, playlist, two target devices and three separate 18:00–21:00 playback windows. The user can edit individual windows, such as changing Sunday to 17:00–20:00.
4. On confirmation, Campaign creates the campaign draft and saves its targets. Scheduling creates one Timefold draft covering the confirmed windows. Every planned playback must fit entirely within a confirmed window as well as the campaign validity period. Scheduling's current input is one continuous window, so this extension requires support for multiple explicit windows in the same draft.
5. The AI workspace streams progress and commentary over SSE. The existing session history holds the request, confirmed inputs and draft references. A retry reuses any drafts already attached to the session. The user reviews and approves the schedule draft, then explicitly confirms publication through the existing Scheduling workflow.

### 3.3 AI provider configuration

Set `ADSYNC_AI_PROVIDER` in the environment or the backend's `.env` file, then restart Spring Boot. Spring AI initializes the selected chat model and exposes it through one shared `ChatClient`.

| `ADSYNC_AI_PROVIDER` | Connection | Model override | Default model |
| --- | --- | --- | --- |
| `ollama` (default) | `ADSYNC_OLLAMA_BASE_URL` defaults to `http://127.0.0.1:11434` | `ADSYNC_OLLAMA_MODEL` | `qwen3.5:4b` |
| `google-genai` | `GEMINI_API_KEY` for the Gemini Developer API | `ADSYNC_GEMINI_MODEL` | `gemini-3.5-flash` |
| `deepseek` | `DEEPSEEK_API_KEY` for the DeepSeek API | `ADSYNC_DEEPSEEK_MODEL` | `deepseek-flash` |

For Ollama, start the local server and install the configured model before using AI, for example with `ollama pull qwen3.5:4b`. The backend connects to Ollama when it makes a model request. For Gemini and DeepSeek, supply the selected provider's key via the environment or the local `.env` file. Once keys and model overrides are set, switching providers requires changing only `ADSYNC_AI_PROVIDER` and restarting the backend. A missing key for the selected cloud provider or an unsupported provider value stops startup with a configuration error.

Model requests use a five-minute timeout by default. Spring applies it as a read timeout for Ollama and DeepSeek, and the Gemini SDK uses the same duration as its request timeout. Ollama chat requests use direct responses with thinking mode disabled by default.

## 4. High-level component view

```mermaid
flowchart TB
    WEB[Web Dashboard]
    SIM[Device Simulator]
    API[Spring Boot Application]

    subgraph APP[Six Business Modules]
      ID[Identity]
      CONTENT[Content]
      CAMP[Campaign]
      DEVICE[Device]
      SCHED[Scheduling]
      AI[AI Workflows]
    end

    PG[(PostgreSQL + pgvector)]
    MINIO[(MinIO)]
    MQTT[(Mosquitto MQTT)]
    CHAT[Selected chat provider]
    FF[FFmpeg]
    TF[Timefold]

    WEB --> API
    SIM <-->|HTTP| API
    SIM <-->|MQTT| MQTT
    API --> ID
    API --> CONTENT
    API --> CAMP
    API --> DEVICE
    API --> SCHED
    API --> AI
    ID --> PG
    CONTENT --> PG
    CONTENT --> MINIO
    CONTENT --> FF
    CAMP --> PG
    DEVICE --> PG
    DEVICE <-->|MQTT| MQTT
    SCHED --> PG
    SCHED --> TF
    AI --> CHAT
    AI --> CAMP
    AI --> DEVICE
    AI --> SCHED
```

## 5. Package structure

Suggested root package:

```text
com.adsync/
├── AdSyncApplication.java
├── config/
├── common/
│   ├── exception/
│   ├── response/
│   ├── validation/
│   └── util/
├── modules/
│   ├── identity/
│   ├── content/
│   │   ├── media/
│   │   ├── playlist/
│   │   └── storage/
│   ├── campaign/
│   ├── device/
│   │   ├── management/
│   │   ├── communication/
│   │   ├── command/
│   │   ├── playback/
│   │   └── cache/
│   ├── scheduling/
│   └── ai/
│       ├── api/
│       ├── application/
│       └── infrastructure/
└── infrastructure/
    ├── mqtt/
    ├── storage/
    └── llm/
```

Within each feature, use only the layers needed:

```text
feature/
├── api/
├── application/
├── domain/
└── infrastructure/
```

The root `infrastructure` package contains shared technical adapters/configuration. It is not a seventh business module. Prefer module-local adapters when an integration belongs to one module.

## 6. Dependency rules

1. Controllers depend on application services, not repositories.
2. Application services coordinate use cases and transactions.
3. Domain rules do not depend on Spring MVC, JPA, MinIO SDK, MQTT client, or LLM SDK.
4. Persistence adapters implement repository contracts.
5. Cross-module access uses public application services/facades or narrow interfaces.
6. Never access another module's JPA repository or persistence entity.
7. Avoid circular module dependencies.
8. Do not introduce a generic event bus unless a concrete MVP requirement needs it.

Example: `SchedulingService` calls a public `DeviceSchedulePublisher` interface. The Device module implements it using its command service and MQTT adapter. Scheduling does not publish MQTT itself.

## 7. Technology choices

| Concern | Choice |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot |
| Build | Maven |
| Architecture | Modular Monolith |
| Persistence | Spring Data JPA / Hibernate |
| Database | PostgreSQL |
| Schema migration | Flyway |
| Vector search | pgvector available for deferred work |
| API docs | springdoc-openapi / Swagger UI |
| Object storage | MinIO (S3-compatible) |
| Messaging | Mosquitto, MQTT v3.1.1, Eclipse Paho |
| AI | Spring AI with local Ollama by default and optional Gemini or DeepSeek |
| Optimization | Timefold Solver |
| Media processing | FFmpeg |
| Testing | JUnit 5, Mockito, Testcontainers |
| Runtime | Docker Compose |

Use mutually compatible stable dependency versions selected when the project is bootstrapped. Do not guess or independently upgrade framework versions during feature work.

## 8. Transaction and integration boundaries

- Keep database transactions short.
- Never hold a database transaction open while uploading/downloading a large object or waiting for an MQTT acknowledgement.
- For MinIO + PostgreSQL operations, use explicit compensation and cleanup because there is no shared transaction.
- For MQTT, persist the command before publishing; update command state based on publish result and application ACK.
- Use idempotency keys for inbound playback events.
- Do not assume MQTT delivery means a device has completed playback or downloaded media.
- Schedule publishing should be an explicit use case after approval.

## 9. Security

- Roles in MVP: `ADMIN`, `USER`.
- Passwords are hashed with BCrypt.
- REST login delegates to Spring Security's `AuthenticationManager`. Its `DaoAuthenticationProvider` loads the account with `UserDetailsService` and verifies the stored BCrypt hash using the same `PasswordEncoder` bean used to create the initial admin.
- Use JWT for API authentication.
- Enforce authorization in application/API boundaries, including each AI workflow and its data access.
- Restrict CORS to configured Web origins.
- Keep MinIO private; use short-lived presigned URLs for device downloads.
- Validate uploaded file type, size, and content; do not trust client headers.
- Store credentials in environment variables, not source control.
- Device authentication must be required for device APIs and MQTT identity/topics. For a local demo, use per-device credentials or a clearly scoped token; do not treat a public device ID as a secret.

## 10. Deployment topology

Docker Compose runs:

- Spring Boot Backend
- PostgreSQL with pgvector extension
- MinIO
- Mosquitto
- Web client (if included in the same local compose environment)

Run Ollama separately for local AI. The backend connects to the configured provider as described in [AI provider configuration](#33-ai-provider-configuration).

Device Simulator can run as a separate process or container and has a persistent mounted local data directory. The Simulator cache is filesystem-based; no SQLite is used.

Persist PostgreSQL, MinIO, Mosquitto, and Simulator data using named volumes or bind mounts.

## 11. Observability and operational behavior

MVP observability consists of structured application logs, health endpoints, command states, device `last_seen_at`, playback logs, and on-demand AI operations summaries. Prometheus/Grafana are out of scope for the initial demo.

Pass compact, authorized device and campaign aggregates to the selected chat provider. With Gemini or DeepSeek, those aggregates and the model prompts go to the provider API. Keep raw playback and device logs within the backend.

## 12. Out of scope

- Microservices and distributed service discovery
- Multi-tenant / Multi-Agency
- Independent native mobile and desktop apps
- Full video editor and transcoding pipeline
- Complex device groups and multi-board NTP synchronization
- Advanced dynamic replanning
- Agent orchestration, conversational RAG, and caption generation
- Kafka, Redis, Elasticsearch, Kubernetes
- Prometheus/Grafana and large-scale load testing
- Voice control/STT and complete automatic TTS briefing
- Required cloud services and cloud object storage in MVP
