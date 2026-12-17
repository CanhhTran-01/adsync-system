# AdSync MVP Implementation Plan

## 1. Delivery objective

Target: 2–3 weeks for a demonstrable MVP, assuming three people work in parallel:
- Backend developer / lead
- Frontend developer
- Device Simulator / Embedded / QA developer

This is a conditional demo target, not a guarantee. The critical risk is integration across Backend, MQTT, Simulator, and frontend. Start integration contracts on day one.

## 2. Definition of done

The MVP is demonstrable when the team can show:

1. User logs in with ADMIN/USER authorization.
2. A `USER` uploads media. MinIO stores the original and PostgreSQL stores metadata that an administrator can review.
3. Admin assigns devices. A `USER` creates their own playlist and campaign, then selects their assigned devices.
4. User requests schedule optimization; Timefold returns a valid draft.
5. User approves and publishes the schedule.
6. Backend sends MQTT command; Simulator receives and acknowledges it.
7. Simulator downloads required media over HTTP, verifies SHA-256, and caches it.
8. Simulator plays cached media while disconnected.
9. Simulator records playback events locally and synchronizes them after reconnect.
10. Backend avoids duplicate playback events.
11. AI interprets a Vietnamese scheduling request and explains the Timefold draft after the user confirms the inputs.
12. AI summarizes device status, schedule acknowledgements, and playback when the user runs the tool.
13. AI reconciles campaign targets with planned and completed playbacks and identifies differences by device.

The [AI workflow design](ARCHITECTURE.md#32-ai-workflows) describes the data and boundaries for these three features.

## 3. Workstream ownership

### Backend Lead (one developer)
- Architecture, schema and Flyway.
- Identity and security.
- Content APIs and MinIO integration.
- Campaign APIs.
- Device APIs, MQTT command/ACK lifecycle.
- Scheduling and Timefold.
- Three AI workflows and authorized reporting queries.
- Integration, tests, Docker Compose and technical review.

### Frontend developer
- Web dashboard and authentication UI.
- Media, playlist and campaign management screens.
- Device list/status and heartbeat display.
- Schedule results, approval and publishing UI.
- Natural-language scheduling, on-demand operations summaries, and campaign reconciliation UI.
- Follow the [AI tool interface design](../frontend/docs/adsync_design_system.md#giao-diện-công-cụ-ai) for the shared request dialog, SSE progress, gradual results, and session history.
- Integrate against documented API contracts; use mocks until endpoints are ready.

### Device Simulator / Embedded / QA developer
- Device token setup and MQTT client.
- Subscribe to commands, publish ACK and heartbeat.
- Download media, verify checksum, local filesystem cache.
- Offline playback simulation.
- Local playback log persistence and reconnect synchronization.
- MQTT integration and end-to-end test support.

## 4. Day-one integration contract

Before parallel implementation, agree and commit:
- UUID formats and device identity.
- MQTT topics and payload JSON.
- Command IDs and ACK semantics.
- Device heartbeat/status payload.
- Media download flow and checksum algorithm.
- Playback event shape and idempotency key.
- API base path and authentication approach.
- A minimal OpenAPI stub and sample MQTT messages.

The Simulator developer must not wait for Backend completion. Use contract fixtures and a local Mosquitto broker immediately.

## 5. Suggested three-week schedule

### Week 1 — Foundation and first integration

Backend:
- Create Spring Boot Maven project and Docker Compose.
- PostgreSQL, Flyway, MinIO and Mosquitto connectivity.
- Identity/JWT and basic authorization.
- Media upload, metadata, MinIO storage and thumbnail processing.
- Playlist and campaign APIs.
- Device catalog and admin assignment, heartbeat and MQTT connection skeleton.

Frontend:
- Project setup, login, base layout.
- Media and campaign management skeleton.
- API client and mock integration.

Simulator:
- Simulator process and persistent data directory.
- MQTT connection, command subscription and ACK.
- Heartbeat.
- HTTP download and local cache skeleton.

Week 1 milestone: login, upload media, create campaign, and a basic MQTT command/ACK round trip.

### Week 2 — Core differentiators

Backend:
- Complete command lifecycle, ACK, retry and idempotency.
- Playback event ingestion.
- Timefold constraints and schedule draft persistence.
- Schedule approval and publish orchestration.
- AI-assisted scheduling with structured input validation, Timefold draft creation, and draft explanation.

Frontend:
- Complete media/playlist/campaign flows.
- Device status.
- Schedule display and approval.
- Vietnamese scheduling input, campaign and time-window review, and draft explanation.

Simulator:
- Download and SHA-256 verification.
- Schedule handling and cache status reporting.
- Playback event generation and local persistence.

Week 2 milestone: campaign → Timefold draft → approval → MQTT → Simulator receives and caches media.

### Week 3 — Offline behavior and demo hardening

Backend:
- Offline log synchronization and duplicate handling.
- Authorized playback aggregates by campaign and device for AI reconciliation.
- Operations summaries started by the user.
- Authorization, unit tests, and error handling for the AI workflows and device APIs.

Frontend:
- Connect operations summaries and campaign reconciliation.
- Error/loading states and demo polish.

Simulator:
- Offline playback using cached media.
- Reconnect and batch log synchronization.
- Restart recovery and failure scenarios.

Team:
- End-to-end rehearsal.
- Fix only demo-blocking defects.
- Prepare sample users, media, devices and campaigns.

Week 3 milestone: full end-to-end demo including offline playback and AI.

## 6. Two-week fallback scope

If only two weeks are available, prioritize:

Must complete:
- Login and role checks.
- Media upload to MinIO.
- Playlist and campaign.
- One working Timefold optimization scenario.
- MQTT command and application ACK.
- Simulator downloads and caches one or more media files.
- One offline playback demonstration.
- Playback log synchronization with duplicate protection.

Keep small:
- One device or one Simulator instance.
- A small fixed set of campaigns and devices.
- Only the four MVP hard constraints and two soft constraints.
- A single scenario per AI workflow, with one campaign and a small set of known playback outcomes.
- Simple dashboard.

Defer:
- Advanced retry policies and extensive command management.
- Dynamic replanning beyond one scenario.
- Agent orchestration, conversational RAG, and caption generation.
- Video editor, transcoding, native mobile/desktop apps.
- Prometheus/Grafana and large-scale performance benchmarks.
- Voice control/STT and full automatic TTS.

## 7. Critical path and risks

| Risk | Mitigation |
|---|---|
| Backend workload too large for one developer | Deliver vertical slices; freeze optional scope |
| MQTT contract changes late | Freeze topics/payloads in Week 1 |
| Simulator starts late | Build against fixtures and broker from day one |
| Timefold scope expands | Keep constraints minimal and use deterministic sample data |
| Ollama too slow/resource-heavy | Use a small local model, optional Docker profile, or stub AI while core flow is built |
| MinIO upload/DB inconsistency | Compensating cleanup and explicit processing states |
| Offline logs duplicate | Stable event UUID and unique database constraint |
| Presigned URL expires | Request a fresh URL when needed |
| Frontend waits for Backend | OpenAPI contract and mock responses |

## 8. Testing priorities

1. Auth and authorization.
2. Media validation, upload, storage and checksum.
3. Campaign date and target-device validation.
4. Timefold hard constraints.
5. MQTT command delivery and application ACK.
6. Duplicate command handling.
7. Duplicate playback event handling.
8. Offline cache playback and log synchronization.
9. AI workflow authorization, invalid scheduling inputs, and missing reporting data.
10. Full end-to-end rehearsal.

## 9. Demo script

1. Log in as ADMIN and assign a device to a USER.
2. Log in as that USER and upload a video and an image.
3. Create a playlist from the uploaded assets.
4. Create a campaign for the playlist and select the assigned device.
5. Enter a Vietnamese scheduling request, confirm the resolved campaigns and time window, and generate the Timefold draft.
6. Show Timefold score and unassigned entries.
7. Approve and publish the schedule.
8. Show MQTT command and Simulator ACK.
9. Show media downloaded and checksum verified.
10. Disconnect Simulator from network and demonstrate cached playback.
11. Reconnect and show playback log synchronization.
12. Ask AI to reconcile the campaign against its target and explain differences between planned and completed playbacks by device.
13. Request an operations summary from the interface and verify the period covered.

## 10. Scope discipline

Do not add a feature merely because it is technically interesting. Every new task must support the end-to-end demo or resolve a real reliability/security issue. Keep the six-module architecture and 16-table baseline unless a concrete requirement proves they are insufficient.
