# MeshLink — Offline MANET Chat (Android)

An infrastructure-free Android messaging application that forms a local **Mobile Ad Hoc Network (MANET)** over Wi-Fi Direct and Bluetooth using Google's Nearby Connections API. Devices discover nearby peers automatically and relay messages across multiple hops without cellular data, SIM cards, or Wi-Fi routers.

Built as an academic capstone project for **Mobile Computing**.

---

## Key Features
- **Zero-Infrastructure Messaging:** Works fully offline (even in Airplane Mode with Wi-Fi and Bluetooth enabled).
- **Multi-Hop Packet Relaying:** Intermediate devices forward messages using Time-To-Live (TTL) hop limits and UUID-based duplicate filtering to prevent broadcast loops.
- **Live Routing Log:** Built-in telemetry tab displaying connected peers, hop paths, TTL decrements, and link-disconnect events in real time.
- **Local Persistence:** Stores chat history offline using Android Room (SQLite).

## Tech Stack
- **Language & UI:** Kotlin, Jetpack Compose (Material 3)
- **P2P Transport:** Google Play Services Nearby Connections (`19.5.1`, `Strategy.P2P_CLUSTER`)
- **Local Storage:** Room Database (SQLite)
- **SDK Targets:** `compileSdk 36` / `targetSdk 36` (Android 16) | `minSdk 26` (Android 8.0+)
- **Testing:** JUnit 5 (routing & TTL unit tests) + 3-device physical field testing

## SDLC Documentation
| Phase | Document | Status |
|---|---|---|
| 1. Planning & Requirements | [Software Requirements Specification](docs/01-requirements-srs.md) | Completed |
| 2. System Design | [Architecture & Protocol Design](docs/02-architecture-design.md) | Completed |
| 3. Implementation | `app/` (Kotlin + Jetpack Compose) | In Progress |
| 4. Testing & Validation | `docs/03-test-plan-and-results.md` | Planned |
| 5. Deployment | `docs/04-deployment-guide.md` & GitHub Releases | Planned |

## Repository Structure
```text
meshlink-manet-chat/
├── docs/          # SDLC artifacts (SRS, Architecture, Test Report, Deployment)
├── assets/        # App screenshots and multi-hop demo captures
├── app/           # Android Studio source code & unit tests
└── README.md
```
