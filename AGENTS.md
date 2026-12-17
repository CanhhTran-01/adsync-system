# AdSync Backend — Instructions for Codex

## 1. Purpose

Build the AdSync MVP as a maintainable Spring Boot backend for a local-first smart advertising system. The MVP covers media and campaign management, schedule optimization with Timefold, MQTT device control, offline playback support, and three AI workflows for scheduling, operations summaries, and campaign playback reconciliation.

The project is implemented by a small team with a 2–3 week demo target. Prefer a working end-to-end vertical slice over speculative abstractions or broad unfinished features.

## 2. Architecture decisions (authoritative)

- Architecture: **Modular Monolith**.
- Organization: **Package by Feature**, with lightweight layers inside each business module.
- Business modules: exactly six:
  1. `identity`
  2. `content` (media, playlist, object storage integration)
  3. `campaign` (campaigns, target devices)
  4. `device` (device management, MQTT, commands, playback logs, device media cache)
  5. `scheduling` (Timefold and schedule lifecycle)
  6. `ai` (natural-language scheduling, operations summaries, campaign playback reconciliation)
- Build: Maven.
- Persistence: PostgreSQL, Spring Data JPA/Hibernate, Flyway.
- The PostgreSQL database includes pgvector for deferred vector search.
- Object storage: MinIO using an S3-compatible adapter.
- Messaging: Mosquitto MQTT broker, MQTT v3.1.1 for MVP, Eclipse Paho client.
- AI: Spring AI with local Ollama. No cloud dependency in the MVP.
- Optimization: Timefold Solver, invoked only through the Scheduling application service.
- Media processing: FFmpeg for media probing and thumbnail generation only.
- API docs: springdoc-openapi / Swagger UI.
- Tests: JUnit 5 and Mockito for unit tests.
- Deployment: Docker Compose, local-first.
- Device Simulator cache: **local filesystem only**. Do not add SQLite.

If the repository already exists, inspect its current structure and conventions before changing it. Do not replace working project configuration without a clear reason.

## 3. Module boundaries

### `identity`
Owns users, authentication, authorization, password hashing, and current-user context.

### `content`
Owns media assets, playlists, playlist items, upload validation, MinIO storage abstraction, FFmpeg processing, and media lifecycle.

### `campaign`
Owns campaigns, campaign-device targeting, campaign validation, and campaign lifecycle. A `USER` account represents the advertiser and owns its campaigns. Campaigns can target approved devices assigned to that account.

### `device`
Owns device registration/status/heartbeat, MQTT communication, command lifecycle and ACK/retry handling, playback event ingestion/idempotency, and device media-cache reporting.

### `scheduling`
Owns schedule versions, schedule entries, Timefold planning, hard/soft constraints, draft approval and publishing orchestration. It must not publish MQTT messages directly; it calls a public Device application interface.

### `ai`
Owns the three AI workflows defined in `docs/ARCHITECTURE.md`. Spring Boot controls each workflow and obtains authorized data through public application services. Ollama interprets requests and explains results.

## 4. Layering inside a module

Use these layers where useful:

- `api`: REST controllers and request/response DTOs.
- `application`: use cases, orchestration, transactions, public module facades.
- `domain`: business models, rules, repository contracts, domain exceptions.
- `infrastructure`: JPA entities/adapters, MinIO/MQTT/LLM/Timefold integrations as appropriate.

Keep this lightweight. Do not create empty packages or interfaces without a concrete boundary or testability benefit. Small modules may omit a layer.

## 5. Dependency rules

- Dependencies point inward toward domain/application contracts.
- A module must not access another module's JPA repositories or private persistence entities.
- Cross-module calls go through an explicitly public application service/facade or a small published interface.
- Avoid circular dependencies. If two modules need each other, introduce a narrow interface owned by the caller or restructure the use case.
- `common` is for genuinely generic primitives only. Do not turn it into a dumping ground for business logic.
- `infrastructure` at the application root is for shared technical configuration/adapters, not a seventh business module.
- Do not introduce microservices, Kafka, Redis, Elasticsearch, Kubernetes, or a distributed event bus for this MVP.

## 6. Database rules

- Keep the 16-table planning baseline in `docs/DATABASE.md`. Tables reserved for future AI work do not require migrations for the three MVP workflows.
- PostgreSQL is the source of truth for business metadata.
- Use UUID primary keys.
- Use Flyway for every schema change. Never rely on Hibernate `ddl-auto=update`.
- Name new Flyway migration files `V<timestamp>__<mo_ta>.sql` using a `yyyyMMddHHmm` timestamp.
- Set Hibernate DDL mode to `validate` (or `none` if validation is intentionally handled elsewhere).
- Use UTC for timestamps; persist instants consistently.
- Use foreign keys, unique constraints, check constraints, and indexes for real invariants.
- Do not store media binary content in PostgreSQL. Store MinIO object keys.
- Do not store expiring presigned URLs in database rows.
- Do not add tables without first explaining why the 16-table baseline cannot support the required MVP behavior.

## 7. API conventions

- Prefix REST endpoints with `/api/v1`.
- Use request and response DTOs; do not expose JPA entities.
- Validate requests with Jakarta Validation.
- Use a consistent error response and centralized exception handling.
- Paginate potentially large collections (media, campaigns, devices, playback logs).
- Apply authorization at the backend for every protected operation.
- Never trust client-supplied MIME type or file extension alone.
- Do not return MinIO credentials or internal storage credentials to clients.

## 8. Media and storage rules

- Upload through Spring Boot for MVP using streaming; avoid loading large files fully into memory.
- Validate allowed media types, file size, actual content/signature where feasible, and file extension consistency.
- Upload originals to private MinIO bucket `adsync-media`.
- Use UUID-based object keys; preserve original filename only as metadata.
- Generate JPEG thumbnails for supported image/video assets.
- Extract duration and dimensions where applicable.
- Compute SHA-256 checksum.
- Use explicit processing states: `UPLOADING`, `PROCESSING`, `READY`, `FAILED`.
- Only `READY` assets may be added to playlists or scheduled.
- If MinIO upload succeeds but database persistence fails, attempt compensating object deletion and log failures.
- Devices receive short-lived presigned GET URLs or a refreshed download URL; never persist the URL.
- Simulator downloads to a temporary file, verifies SHA-256, then atomically moves it into its final cache location.
- MQTT transports commands/metadata, never large media binaries.

## 9. MQTT and device rules

- Use topic convention from `docs/MQTT_PROTOCOL.md`.
- Use QoS 1 for MVP command and acknowledgement messages.
- QoS 1 is at-least-once delivery; application-level idempotency is mandatory.
- Every command has a unique `command_id`.
- Device deduplicates processed command IDs.
- Backend tracks command state and bounded retries; never retry forever.
- Heartbeats update `last_seen_at` and device status.
- Playback events have unique `event_id`; duplicate events must not create duplicate rows.
- Do not assume MQTT delivery means the device completed the requested action; wait for application ACK.

## 10. Scheduling rules

- Timefold is called only from the Scheduling module.
- Timefold computes a plan; it does not publish MQTT.
- MVP hard constraints: no overlapping entries per device, campaign validity window, target-device membership, media readiness/validity.
- MVP soft constraints: prioritize higher-priority campaigns and improve target play-count fulfillment.
- Save new plans as drafts. Publishing requires explicit user confirmation/approval.
- Keep already executed schedule entries immutable during the MVP replanning simulation.

## 11. AI rules

- Implement the three AI features as fixed workflows selected by the user's action. Agent orchestration is deferred.
- Validate model-generated scheduling inputs through the existing Scheduling application service. Timefold creates a draft, and the user approves it and confirms publication.
- Run the operations summary when the user starts it from the interface.
- Apply account authorization before loading schedules, device state, commands, or playback events. Spring Boot calculates numeric results, and Ollama interprets requests and explains the supplied facts.
- Pass structured, filtered data to the LLM. Keep repository access, SQL execution, and raw device logs outside the model boundary. Report missing evidence explicitly.

## 12. Testing and delivery

- Write unit tests only. Do not add integration tests or Testcontainers.
- Prioritize unit tests for auth, media lifecycle, schedule constraints, MQTT command/ACK, idempotent playback ingestion, and offline log sync.
- Keep Docker Compose reproducible with persistent volumes and health checks.
- Update documentation when a decision, API contract, schema, or MQTT payload changes.
- Do not claim a feature is complete unless it is implemented and tested.
- Keep commits focused and avoid unrelated refactoring.

## 13. Out of scope unless explicitly requested

- Independent native mobile and desktop clients.
- Multi-agency / multi-tenant architecture.
- Full video editor, transcoding pipeline, media version history.
- Complex device groups and multi-board clock synchronization.
- Advanced dynamic replanning.
- Prometheus/Grafana and large-scale benchmarking.
- Voice control/STT and fully automated TTS startup briefing.
- Cloud deployment or cloud AI providers.

## 14. Working protocol for Codex

- Begin every new conversation in discussion mode. Discuss the request before editing any code. End each discussion response with the exact question “Bạn có muốn tôi chỉnh code ngay không ?” Continue discussing until the user explicitly agrees to the code changes.
- Break backend implementation into small, reviewable steps. Before editing, outline the steps in order and name the exact method, file, or tightly related changes in the first step. A single method is enough when it can be reviewed on its own.
- Implement one approved backend step per turn. If the user asks to start coding and the first step has been agreed, implement that step. If the step is still unclear, propose its exact scope and wait for the user to approve it.
- After each backend step, run the checks relevant to that step, report the affected files and results, and propose the next small step. Stop for the user to review. Continue only when the user explicitly asks to proceed, such as “code tiếp”, and apply that approval to the next proposed step only.
- Keep backend work within the approved scope. After finishing backend work, discuss any proposed frontend changes and begin editing frontend code only after the user explicitly approves that frontend scope.
- Frontend and Simulator work may each be completed in one pass once the user approves the relevant scope. Follow any intermediate reviews the user requests.
- When the user asks to commit, provide the `git add` and `git commit` commands for each coherent feature group. Leave command execution to the user.
  - Review all staged, unstaged, and untracked changes reported by Git across the entire repository, including frontend and backend. Cover every change in the draft. Prefer separate frontend and backend commits, even when they implement the same feature.
  - Stage each group with `git add --` and its specific repository-relative paths. Write the `git commit` command in the user's shell syntax so it preserves the multiline message.
  - Use a Conventional Commits subject in the form `<type>(<scope>): <description>`. Use a short imperative description.
  - Leave one blank line below the subject. Write a list of changes beneath it and start each item with `- `. Wrap long descriptions onto continuation lines as needed.

Before implementing a task:
1. Read this file and the relevant document under `docs/`.
2. Inspect the existing repository and identify affected modules.
3. State a short implementation plan and files likely to change.
4. Preserve the six-module architecture and 16-table baseline.
5. Build the smallest complete vertical slice. Apply the individual approval steps to backend work.
6. Add or update unit tests as needed and update documentation.
7. Run relevant tests and builds.
8. At the end of each assigned task, summarize all changes and outcomes. Include the affected files, exact test and build results, and any failures, skipped checks, or unfinished work.

When requirements are ambiguous, ask one focused question rather than inventing a new architectural decision.

## 15. Quy ước viết code

- Mỗi class có một trách nhiệm chính. Tách class khi nó phải xử lý nhiều phần việc độc lập.
- Dùng một `record` cha để đại diện cho mỗi khối nghiệp vụ và khai báo các thành phần liên quan bằng nested `record`. Khi cần biểu diễn quan hệ giữa chúng, dùng `record` tổng hợp chứa record cha và các thành phần liên quan.
- Ánh xạ quan hệ giữa các JPA entity theo một chiều. Chỉ một phía giữ tham chiếu đối tượng. Ưu tiên tham chiếu bằng ID giữa các khối nghiệp vụ.
- Giữ method khoảng 45–50 dòng trở xuống. Khi một method dài hoặc khó theo dõi, tách theo bước nghiệp vụ có tên rõ nghĩa.
- Ưu tiên cách triển khai đơn giản, dễ đọc. Đặt tên class, method và biến theo chức năng hoặc ý nghĩa của dữ liệu.
- Ưu tiên Lombok cho constructor, getter và các phần lặp lại khi annotation thể hiện rõ hành vi. Viết tường minh khi cần kiểm tra dữ liệu hoặc thực hiện bước khởi tạo.
- Viết comment bằng tiếng Việt. Với method xử lý nghiệp vụ, ghi ngắn gọn các bước chính, quy tắc hoặc lý do cần biết để theo dõi luồng. Bỏ qua comment lặp lại thao tác đã rõ từ tên hoặc câu lệnh.
