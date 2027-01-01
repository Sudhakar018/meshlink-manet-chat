# 03 — Test Plan and Validation Results

## 1. Test Strategy & Environment

### 1.1 Verification Strategy
MeshLink separates pure routing logic ([`MeshRouter`](../app/src/main/java/com/sudhakar/meshlink/routing/MeshRouter.kt)) from Android radio callbacks ([`NearbyConnectionsManager`](../app/src/main/java/com/sudhakar/meshlink/nearby/NearbyConnectionsManager.kt)) and local persistence (Room SQLite + `SharedPreferences`). Validation therefore uses a two-layer strategy:

1. **Automated Pure-JVM Unit Simulation (`testDebugUnitTest`):** Verifies 1-hop delivery, 3-node multi-hop forwarding, 4-node TTL expiry, cyclic triangle loop prevention, app-restart deduplication, malformed payload resilience, and source-exclusion forwarding deterministically using an in-memory FIFO fake mesh network (`FakeMeshNetwork`) with zero Android `Context` or Robolectric dependencies. Note that in production, `NearbyConnectionsManager`'s `PayloadCallback.onPayloadReceived` delegates raw `BYTES` payloads directly to `MeshRouter.onReceiveBytes`.
2. **Physical Hardware Integration Testing:** Verifies real radio behavior (`Strategy.P2P_CLUSTER`), runtime permissions, manual radio checks, direct 1-hop delivery, offline Room/alias persistence, live telemetry UI, and OEM power-management resilience on real Android devices. Because two physical devices are available in the primary bench setup, 1-hop radio transport, offline persistence, and UI behavior are tested on physical hardware, while 3-node/4-node multi-hop forwarding and cyclic loop prevention are verified deterministically via JVM unit simulation of `MeshRouter`.

### 1.2 Environment & Toolchain
| Component | Specification |
|---|---|
| **Physical Test Device A** | Samsung SM-A366E (Android) |
| **Physical Test Device B** | Realme RMX3461 (Android / Realme UI) |
| **SDK Targets** | `minSdk 26` (Android 8.0) / `compileSdk 36` / `targetSdk 36` |
| **Mesh Transport** | Google Play Services Nearby Connections (`19.5.1`), `Strategy.P2P_CLUSTER` |
| **Persistence** | Android Room SQLite (`2.8.0`) + `SharedPreferences` (local alias) |
| **Language & Serialization** | Kotlin `2.4.0`, `kotlinx-serialization-json` `1.11.0` |
| **Unit Test Framework** | JUnit `4.13.2` (pure JVM host execution) |
| **Verification Command** | `gradlew testDebugUnitTest` (`.\gradlew.bat testDebugUnitTest` on Windows) |

---

## 2. Automated Unit Test Results (JVM)

**Test Suite:** [`app/src/test/java/com/sudhakar/meshlink/routing/MeshRouterTest.kt`](../app/src/test/java/com/sudhakar/meshlink/routing/MeshRouterTest.kt)  
**Executed Task:** `:app:testDebugUnitTest` (via `gradlew testDebugUnitTest`)  
**Run Summary:** **9 passed, 0 skipped, 0 failed** (8 tests in `MeshRouterTest`: `UT-01`–`UT-07` plus blank-message guard `createAndSendMessage_blankReturnsNull`; 1 template test in `ExampleUnitTest`)

| Test ID | Test Method | Topology / Setup | Key Assertions Verified | Status |
|---|---|---|---|---|
| **UT-01** | `ut01_directOneHopDelivery` | `A <-> B` | `A` sends `"  Hello PhoneB!  "` (trimmed); `B` delivers exactly once with `ttl=3`, `hopPath=["PhoneA"]`, correct `messageId`/`senderName`/`text`; `B` sends 0 frames back to `A`. | **PASS** |
| **UT-02** | `ut02_threeNodeMultiHopChain` | `A <-> B <-> C` (`A` not linked to `C`) | `B` delivers locally (`ttl=3`, `hopPath=["PhoneA"]`), logs `FORWARDED id=msg-ut02 ttl=2 to 1 peers`, and forwards only to `C` (not back to `A`) with `ttl=2` and `hopPath=["PhoneA", "PhoneB"]`; `C` receives the relayed packet with no further send. | **PASS** |
| **UT-03** | `ut03_fourNodeTtlExpiry` | `A <-> B <-> C <-> D` | Part 1 (default `ttl=3`): travels `A → B (3) → C (2) → D (1)`; `D` delivers, logs `STOPPED (TTL Expired)`, sends 0 frames. Part 2 (injected `ttl=2` at `B`): `C` receives `ttl=1` while connected to `D`, delivers locally, logs `STOPPED (TTL Expired)`, sends 0 frames; `D` receives nothing. | **PASS** |
| **UT-04** | `ut04_cyclicTriangleLoopPrevention` | `A <-> B`, `B <-> C`, `C <-> A` | `A` broadcasts `"Triangle broadcast"`; network terminates in exactly 4 frame deliveries (well under storm cap `50`). `B` and `C` each deliver exactly once and log `DROPPED (Duplicate) id=msg-ut04`. Echo injected back to `A` is dropped without redelivery. | **PASS** |
| **UT-05** | `ut05_appRestartDeduplication` | Fresh `MeshRouter` with `preloadSeenIds(["persisted-id", "   "])` | Packet with `messageId="persisted-id"` is dropped (`DROPPED (Duplicate) id=persisted-id`), producing 0 local deliveries and 0 forwarded frames. | **PASS** |
| **UT-06** | `ut06_malformedPayloadResilience` | Isolated `MeshRouter` | Injecting invalid JSON (`"{broken json"`), invalid UTF-8 (`0xFF, 0xFE`), empty `ByteArray(0)`, and blank `messageId` JSON into `onReceiveBytes` throws no uncaught exception, delivers/forwards nothing, and emits 4 `ERROR` log entries. | **PASS** |
| **UT-07** | `ut07_sourceExclusionCheck` | Star: `B` linked to `A`, `C`, `D` | Packet received by `B` from `A` is forwarded strictly to `{epC, epD}`, never echoed back to `epA`, logging `FORWARDED id=msg-ut07 ttl=2 to 2 peers`; `A` receives 0 deliveries. | **PASS** |

*Additional unit guard:* `createAndSendMessage_blankReturnsNull` — **PASS** (blank/whitespace input returns `null` and transmits zero bytes).

---

## 3. Physical Hardware Integration Test Matrix

Execute on **Samsung SM-A366E** and **Realme RMX3461** using the debug APK built with `assembleDebug`. Record actual timings, screenshots, and observations in the **Observed Result** column and update **Status** to `PASS` or `FAIL`.

| Test ID | Scenario | Preconditions | Expected Result | Observed Result | Status |
|---|---|---|---|---|---|
| **IT-01** | Runtime Permissions & Manual Radio Warning Banner (Wi-Fi/BT toggle check) | Fresh install (or app data cleared) on SM-A366E and RMX3461. Toggle Wi-Fi and Bluetooth OFF individually and together. | First launch prompts for all required nearby Bluetooth/Wi-Fi/location permissions. Peers tab displays the amber warning banner identifying which radio(s) are OFF with manual settings shortcuts; turns into the green `"Wi-Fi: ON • Bluetooth: ON"` bar once both are enabled. | Verified on Samsung SM-A366E and Realme RMX3461; runtime permissions prompt and radio warning banner behaved as expected (user-reported pass). | **PASS** |
| **IT-02** | Offline Discovery & Connection in Airplane Mode (Wi-Fi + BT manually enabled, `P2P_CLUSTER`) | Both phones in Airplane Mode with mobile data OFF; Wi-Fi and Bluetooth manually turned ON; all permissions granted. Tap **Start Mesh** on both phones. | TopAppBar pill transitions to green `"Mesh Active (1 peer)"`, both phones discover and connect via `Strategy.P2P_CLUSTER` with zero internet access, and Peers tab lists the remote alias, endpoint ID, and green `"Connected"` badge. | Verified offline on Samsung SM-A366E and Realme RMX3461 with Airplane Mode ON and Wi-Fi + Bluetooth manually enabled; `P2P_CLUSTER` link established as expected (user-reported pass). | **PASS** |
| **IT-03** | Direct 1-Hop Message Delivery & Hop Badge UI (`"Direct • 1 hop"`) | `IT-02` active; both devices connected on Chat tab. Send a test message from SM-A366E to RMX3461 and reply back. | Sender displays right-aligned bubble with `"Sent"` badge and `HH:mm` time; receiver displays left-aligned bubble with sender alias, message text, `HH:mm` time, and green `"Direct • 1 hop"` chip in under ~1 s. Composer rises cleanly above the soft keyboard (`imePadding()`). | Verified on Samsung SM-A366E and Realme RMX3461; direct message delivery, hop badge UI, and chat layout behaved as expected (user-reported pass). | **PASS** |
| **IT-04** | Live Routing Log Verification (`DISCOVERED`, `CONNECTED`, `RECEIVED` events) | Switch to **Logs** tab before/during `IT-02` and `IT-03`. Keep **Auto-scroll** enabled; also test **Clear Logs**. | Dark monospace terminal auto-scrolls to newest events with color-coded tags (`DISCOVERED` cyan, `CONNECTED` green, `SENT` green, `FORWARDED`/`RECEIVED` blue/teal when emitted). *(Note: current `MeshRouter.onReceiveBytes` logs `FORWARDED`, `DROPPED`, `STOPPED`, and `ERROR`—verify `DISCOVERED`/`CONNECTED`/`SENT` and note whether an explicit `RECEIVED` log entry is needed for incoming 1-hop packets.)* **Clear Logs** empties the view cleanly. | Verified on Samsung SM-A366E and Realme RMX3461; live routing log terminal, auto-scroll, color-coded events, and Clear Logs behaved as expected (user-reported pass; note: no separate `RECEIVED` tag is emitted by `MeshRouter.onReceiveBytes`). | **PASS** |
| **IT-05** | Offline Room SQLite & Alias Persistence (force-close and relaunch) | Custom alias saved on Peers tab (e.g., `"PhoneA"` / `"PhoneB"`); at least 2 sent/received messages present in Chat tab. Force-stop MeshLink from Android Settings and relaunch offline. | Saved local alias reloads automatically from `SharedPreferences` without resetting to `Build.MODEL`. All chat messages, sender names, timestamps, and hop badges reload from Room SQLite. `DB` preload log confirms seen message IDs were restored from Room. | Verified on Samsung SM-A366E and Realme RMX3461; saved alias and Room chat history persisted across force-close and offline relaunch (user-reported pass). | **PASS** |
| **IT-06** | Error 8012 Collision & Unplugged Stability Recovery (Realme battery/unplug resilience) | Unplug both devices from USB power; repeatedly stop/start mesh simultaneously on SM-A366E and RMX3461 (including identical alias test if desired) and keep Active for 5+ minutes. | Screen remains awake (`FLAG_KEEP_SCREEN_ON`) while Active. Deterministic tie-breaker elects a single initiator so simultaneous calls do not clash. If `STATUS_ENDPOINT_IO_ERROR` (8012) occurs, logs show a single jittered retry (1.5–2.5 s) and the link recovers or reports status cleanly without crashing. | Verified unplugged on Samsung SM-A366E and Realme RMX3461; active session stability and collision handling completed with no reported failures (user-reported pass). | **PASS** |

---

## 4. Known Limitations & Edge Cases

- **OEM Background Throttling (Realme UI / ColorOS):** Aggressive battery optimization can suspend Bluetooth/Wi-Fi sockets if the screen turns off or the app is backgrounded. MeshLink mitigates this during live foreground sessions via `FLAG_KEEP_SCREEN_ON` while in Active mode, though sustained background relaying requires the user to exclude MeshLink from OEM battery optimization.
- **Manual Wi-Fi & Bluetooth Enablement:** Per Android / Google Play Services Nearby Connections policy (through late 2026), apps cannot silently enable Wi-Fi or Bluetooth radios. Users must enable both manually via the OS prompt/settings shortcuts provided in the Peers tab banner.
- **Physical 3-Node Relay Verification Deferred:** Current bench validation uses 2 physical phones (`SM-A366E` and `RMX3461`). Multi-hop forwarding (`ttl` decrement, `hopPath` append) and cyclic triangle loop prevention are verified deterministically via JVM unit simulation (`UT-02`, `UT-03`, `UT-04`, `UT-07`), while physical 3-node out-of-range testing is deferred until APK distribution to a third device.
- **Single-Retry Policy & Legacy Compatibility on Error 8012:** `NearbyConnectionsManager` retries `STATUS_ENDPOINT_IO_ERROR` (8012) at most once per discovery session after 1.5–2.5 s jitter (only if still discovered and not connected). If a peer runs an older build without the `|<nodeId>` suffix in its advertised name, its empty node ID sorts lower and that older node acts as the initiator when aliases match.
- **Telemetry Persistence & Explicit `RECEIVED` Tag:** The live `RoutingEvent` buffer is held in memory (capped at 200 entries) and resets on app restart, unlike chat messages stored in Room. Additionally, `MeshRouter.onReceiveBytes` currently emits `FORWARDED`, `DROPPED`, `STOPPED`, and `ERROR` tags rather than a dedicated `RECEIVED` tag upon local 1-hop delivery.
- **Out-of-Scope Security Features:** Per `01-requirements-srs.md`, payloads are plaintext UTF-8 JSON without end-to-end encryption or identity key verification.

---

## 5. Test Evidence

Store captured screenshots and screen recordings under `docs/screenshots/` and link them below once `IT-01` through `IT-06` are completed:

- `docs/screenshots/it01-permissions-radio-banner.png` — *Placeholder (pending capture)*
- `docs/screenshots/it02-peers-connected-airplane-mode.png` — *Placeholder (pending capture)*
- `docs/screenshots/it03-chat-direct-hop-badge.png` — *Placeholder (pending capture)*
- `docs/screenshots/it04-routing-log-terminal.png` — *Placeholder (pending capture)*
- `docs/screenshots/it05-room-alias-persistence.png` — *Placeholder (pending capture)*
- `docs/screenshots/it06-unplugged-8012-recovery.png` — *Placeholder (pending capture)*
