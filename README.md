# MeshLink — Offline MANET Chat (Android)

An infrastructure-free Android messaging app that forms a local **Mobile Ad Hoc Network (MANET)** over Wi-Fi Direct and Bluetooth using Google Play Services Nearby Connections. Devices discover nearby peers automatically and relay messages across multiple hops with zero cellular data, SIM cards, or Wi-Fi routers.

Built as an academic capstone project for **Mobile Computing**.

---

## Core Features
- **Zero-Infrastructure Offline Chat:** Functions completely offline—even in Airplane Mode with Wi-Fi and Bluetooth manually enabled.
- **P2P_CLUSTER Discovery & Collision Handling:** Automatic advertising/discovery via `Strategy.P2P_CLUSTER`, deterministic alias/node-ID tie-breaker to prevent simultaneous connection clashes, single jittered retry on `STATUS_ENDPOINT_IO_ERROR` (8012), and `FLAG_KEEP_SCREEN_ON` while active.
- **Multi-Hop TTL Relaying & Loop Prevention:** Pure-Kotlin [`MeshRouter`](app/src/main/java/com/sudhakar/meshlink/routing/MeshRouter.kt) decrements TTL, appends relay aliases to `hopPath`, excludes the source peer when forwarding, and drops duplicate `messageId` packets (including persisted IDs preloaded on restart).
- **Offline Persistence:** Stores chat history locally in Room SQLite and persists the user's chosen local alias in `SharedPreferences` across restarts.
- **3-Tab Material 3 Compose UI:**
  1. **Chat** — Bubbles with `HH:mm` timestamps and hop badges (`Sent`, `Direct • 1 hop`, `Relayed • N hops via ...`), `imePadding()` composer, and Clear Chat confirmation.
  2. **Peers** — Permission/radio status banners with manual OS shortcuts, persistent alias editor, **Start / Stop Mesh** toggle, and connected peer list.
  3. **Logs** — Terminal-style monospace telemetry screen with keyword color-coding (`DISCOVERED`, `CONNECTED`, `FORWARDED`, `RECEIVED`, `DROPPED`, `STOPPED`, `ERROR`, `DISCONNECTED`), Auto-scroll toggle, and Clear Logs.

## Tech Stack
| Layer | Technology / Version |
|---|---|
| **Language** | Kotlin `2.4.0` (JVM target `11`) |
| **UI Framework** | Jetpack Compose + Material 3 (Compose BOM `2026.02.01`) |
| **P2P Transport** | Google Play Services Nearby Connections (`19.5.1`, `Strategy.P2P_CLUSTER`) |
| **Local Storage** | Android Room (`2.8.0`) + KSP (`2.3.16`) + `SharedPreferences` |
| **Serialization** | `kotlinx-serialization-json` (`1.11.0`) |
| **Testing** | JUnit 4 (`4.13.2`) pure-JVM simulation + physical device tests (Samsung SM-A366E & Realme RMX3461) |
| **Android SDK** | `minSdk 26` (Android 8.0) / `compileSdk 36` / `targetSdk 36` (Android 16) |

## SDLC Documentation
| Phase | Document | Status |
|---|---|---|
| 1. Planning & Requirements | [Software Requirements Specification](docs/01-requirements-srs.md) | Completed |
| 2. System Design | [Architecture & Protocol Design](docs/02-architecture-design.md) | Completed |
| 3. Testing & Validation | [Test Plan & Validation Results](docs/03-test-plan-and-results.md) | Completed |
| 4. Deployment & Sideloading | [Deployment & Installation Guide](docs/04-deployment-guide.md) | Completed |

## Download & Install (`v1.0.0`)
1. Download **`MeshLink-v1.0.0.apk`** from the [GitHub Releases (`v1.0.0`)](https://github.com/Sudhakar018/meshlink-manet-chat/releases/tag/v1.0.0) page (all releases: [Releases](https://github.com/Sudhakar018/meshlink-manet-chat/releases)).
2. If you previously installed a debug build, uninstall it first to avoid a signature mismatch.
3. Enable **Install unknown apps** when prompted and install the APK.
4. Launch MeshLink, grant the requested Bluetooth/Wi-Fi/location permissions, and manually turn **both Wi-Fi and Bluetooth ON** (even in Airplane Mode).

For detailed sideloading instructions, signing steps, and OEM battery-optimization tips (Realme UI, Xiaomi, Samsung), see [`docs/04-deployment-guide.md`](docs/04-deployment-guide.md).

## Build & Test Commands
```bash
# macOS / Linux
./gradlew assembleDebug
./gradlew testDebugUnitTest

# Windows (PowerShell)
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
```

## Repository Structure
```text
meshlink-manet-chat/
├── app/
│   ├── build.gradle.kts          # Version config (v1.0.0), dependencies, release settings
│   ├── proguard-rules.pro        # Starter R8 keep rules for MeshPacket & kotlinx.serialization
│   └── src/
│       ├── main/java/com/sudhakar/meshlink/
│       │   ├── data/             # Room entities, DAO, database, repository
│       │   ├── nearby/           # NearbyConnectionsManager, radio monitor, models
│       │   ├── permissions/      # Android 8–16 runtime permission helpers
│       │   ├── routing/          # Pure-Kotlin MeshPacket & MeshRouter
│       │   └── ui/               # 3-tab Material 3 Compose UI & MeshViewModel
│       └── test/                 # Pure-JVM MeshRouterTest (UT-01..UT-07)
├── docs/
│   ├── 01-requirements-srs.md
│   ├── 02-architecture-design.md
│   ├── 03-test-plan-and-results.md
│   └── 04-deployment-guide.md
└── README.md
```
