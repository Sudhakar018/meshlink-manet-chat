# 01 — Software Requirements Specification (SRS)

## 1. Problem Statement
Conventional mobile messaging apps fail completely during cellular outages, natural disasters, rural dead zones, or congested campus events because they depend on centralized servers and internet gateways. **MeshLink** solves this by enabling Android devices to self-organize into a decentralized peer-to-peer mesh (MANET) and relay messages across intermediate phones.

## 2. Project Scope
- **In Scope:** Local peer discovery, multi-hop text message relaying (up to 3 hops), duplicate-packet suppression, offline chat history storage, and a live network/routing monitor screen.
- **Out of Scope:** Cloud sync, internet fallback, voice/video calls, end-to-end cryptographic key servers, and Google Play Store distribution.

## 3. Functional Requirements
| ID | Requirement | Description |
|---|---|---|
| **FR-01** | User Alias Setup | Users set a local display nickname on first launch without creating an account or requiring internet. |
| **FR-02** | Peer Discovery & Mesh Join | The app advertises its presence and discovers nearby peers automatically using `Strategy.P2P_CLUSTER`. |
| **FR-03** | Radio Status Check | On launch, the app verifies that Wi-Fi and Bluetooth are enabled and prompts the user manually if either is off. |
| **FR-04** | Multi-Hop Message Relaying | When a node receives a packet with `ttl > 1`, it decrements `ttl` by 1, appends its alias to `hopPath`, and forwards the packet to all other connected peers. |
| **FR-05** | Loop Prevention | Every node maintains a cache of seen `messageId` values and silently drops duplicate packets or packets where `ttl == 0`. |
| **FR-06** | Live Routing Telemetry | A dedicated **Routing Log** tab displays timestamps, connected endpoint IDs, hop counts, forwarded packets, and link-loss events. |
| **FR-07** | Offline Persistence | Sent and received messages persist locally in SQLite via Android Room across app restarts. |

## 4. Non-Functional Requirements
- **NFR-01 (Offline Autonomy):** 100% of core features must function with mobile data turned off or Airplane Mode enabled (Wi-Fi + Bluetooth on).
- **NFR-02 (Latency):** Single-hop local delivery should complete in under 1 second; 2-hop relay delivery in under 3 seconds under normal indoor range.
- **NFR-03 (Compatibility):** Must install and run via signed APK on physical Android devices running Android 8.0 (API 26) through Android 16 (API 36).
- **NFR-04 (Reliability):** Node disconnects must be detected gracefully without crashing the app, updating the active peer count immediately.

## 5. Required Android Permissions
- `BLUETOOTH_SCAN`, `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT` (Android 12+)
- `NEARBY_WIFI_DEVICES` (Android 13+)
- `ACCESS_FINE_LOCATION` (required by Android OS for peer-to-peer Wi-Fi/BLE scanning on older builds)
