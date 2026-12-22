# 02 — System Architecture & Protocol Design

## 1. High-Level Architecture (MVVM)
The application separates Android radio callbacks from routing logic so the multi-hop engine can be unit-tested independently of physical hardware.

```mermaid
flowchart TB
    UI["Jetpack Compose UI<br/>(Chat Screen | Peers | Routing Log)"]
    VM["MeshViewModel<br/>(StateFlow UI State)"]
    ROUTER["MeshRouter<br/>(TTL Decrement, Deduplication, Hop Tracking)"]
    NEARBY["NearbyConnectionsManager<br/>(P2P_CLUSTER Advertising & Discovery)"]
    DB[("Room SQLite DB<br/>(Chat History)")]

    UI <--> VM
    VM <--> ROUTER
    ROUTER <--> NEARBY
    VM <--> DB
```

## 2. Multi-Hop Relaying Flow (3-Node MANET Demo)
When **Phone A** and **Phone C** are out of direct range (or only linked via **Phone B**), Phone B acts as an intermediate router:

```mermaid
sequenceDiagram
    participant A as Phone A (Sender)
    participant B as Phone B (Relay Node)
    participant C as Phone C (Receiver)

    Note over A,C: All devices in Airplane Mode (Wi-Fi & Bluetooth ON)
    A->>B: Packet {msgId: "u1", ttl: 3, hopPath: ["PhoneA"]}
    Note right of B: Not in seenIds -> Store & Display<br/>Decrement ttl (3 -> 2), append "PhoneB"
    B->>C: Forward {msgId: "u1", ttl: 2, hopPath: ["PhoneA", "PhoneB"]}
    Note right of C: Not in seenIds -> Store & Display (2 hops)
    C-->>B: Re-broadcast {msgId: "u1", ttl: 1}
    Note right of B: "u1" already in seenIds -> DROP (Loop Prevented)
```

## 3. Mesh Packet JSON Schema
Messages are serialized to UTF-8 JSON bytes and transmitted as `Payload.fromBytes(...)`:

```json
{
  "messageId": "550e8400-e29b-41d4-a716-446655440000",
  "senderName": "PhoneA",
  "text": "Testing 2-hop offline relay!",
  "timestamp": 1766412600000,
  "ttl": 3,
  "hopPath": ["PhoneA"]
}
```

## 4. Loop-Prevention & Forwarding Algorithm
On receiving any packet `P` from neighbor `endpointId`:
1. If `P.messageId` is already in `seenMessageIds` → log `DROPPED (Duplicate)` and stop.
2. Add `P.messageId` to `seenMessageIds` and save `P` to Room DB + UI chat stream.
3. If `P.ttl <= 1` → log `STOPPED (TTL Expired)` and do not forward.
4. Otherwise, construct `P_next` with `ttl = P.ttl - 1` and `hopPath = P.hopPath + localAlias`.
5. Broadcast `P_next` to every connected peer **except** the `endpointId` that sent it, and log `FORWARDED`.

## 5. Screen Navigation Plan (3 Tabs)
1. **Mesh Chat:** Broadcast chat feed showing sender alias, timestamp, and a badge displaying hop count (e.g., `Direct` or `2 hops via PhoneB`).
2. **Nearby Peers:** Start/Stop Mesh toggle, radio status banner (Wi-Fi/Bluetooth check), and list of currently connected peer names.
3. **Routing Log:** Live chronological terminal-style log of `DISCOVERED`, `CONNECTED`, `FORWARDED`, `DROPPED`, and `DISCONNECTED` events for capstone demonstration.
