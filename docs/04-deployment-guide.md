# 04 — Deployment & Installation Guide (`v1.0.0`)

## 1. Build Prerequisites

| Requirement | Version / Specification |
|---|---|
| **IDE** | Android Studio (current stable release supporting AGP `9.5.3`) |
| **JDK** | JDK 11 or newer (bundled Android Studio JBR recommended; `compileOptions` targets Java 11) |
| **Gradle** | Included Gradle Wrapper (`gradlew` / `gradlew.bat`) |
| **Android SDK** | `compileSdk 36`, `targetSdk 36` (Android 16), `minSdk 26` (Android 8.0+) |
| **Kotlin / Plugins** | Kotlin `2.4.0`, KSP `2.3.16`, Compose Compiler, `kotlin-serialization` |

Verify the project builds and passes unit tests before cutting a release:

```bash
# macOS / Linux
./gradlew testDebugUnitTest assembleDebug

# Windows (PowerShell)
.\gradlew.bat testDebugUnitTest assembleDebug
```

---

## 2. Generating a Signed Release APK

Release configuration in [`app/build.gradle.kts`](../app/build.gradle.kts) ships with:
- `versionCode = 1`
- `versionName = "1.0.0"`
- `isMinifyEnabled = false` (avoids R8 stripping reflection-based Room or `kotlinx-serialization` metadata in v1.0.0; starter keep rules are already prepared in [`app/proguard-rules.pro`](../app/proguard-rules.pro) for future minification).

### Steps in Android Studio
1. Open the project in Android Studio and wait for Gradle Sync to finish cleanly.
2. Select **Build → Generate Signed App Bundle / APK…**
3. Choose **APK** and click **Next**.
4. Under **Key store path**, click **Create new…** (or select your existing release keystore):
   - **Store the `.jks` keystore OUTSIDE the Git repository** (for example, in a secure local folder such as `~/keystores/meshlink-release.jks`).
   - Record the keystore password, key alias, and key password safely in a password manager. Never commit `.jks`, `.keystore`, or `keystore.properties` files (all are excluded by [`.gitignore`](../.gitignore)).
5. Click **Next**, select build variant **release**, and click **Create**.
6. Locate the signed artifact in `app/release/app-release.apk` and rename a copy to **`MeshLink-v1.0.0.apk`** for distribution.

> **Security Check:** Confirm `git status` does not show any `.jks`, `.keystore`, `keystore.properties`, `.apk`, or `.aab` files before committing or pushing.

---

## 3. End-User Sideloading Instructions

1. **Download the APK:** Open the [GitHub Releases (`v1.0.0`)](https://github.com/Sudhakar018/meshlink-manet-chat/releases/tag/v1.0.0) page on your Android phone (Android 8.0 / API 26 or newer) and download **`MeshLink-v1.0.0.apk`**.
2. **Remove Prior Debug Builds:** If a debug version of MeshLink is already installed, **uninstall it first**. Android blocks installing a release-signed APK over a debug-signed build with the same `applicationId` (`com.sudhakar.meshlink`) due to signature mismatch.
3. **Allow Sideloading:** Open the downloaded APK from your browser or Files app. When prompted, toggle on **Allow from this source** ("Install unknown apps") and tap **Install**.
4. **Grant Runtime Permissions:** Launch MeshLink and accept the requested permissions so Nearby Connections can discover peers:
   - **Android 13+ (API 33+):** Bluetooth Scan, Bluetooth Advertise, Bluetooth Connect, and Nearby Wi-Fi Devices.
   - **Android 12 (API 31–32):** Bluetooth Scan, Bluetooth Advertise, Bluetooth Connect, and Fine Location.
   - **Android 8.0–11 (API 26–30):** Fine Location.
5. **Enable Wi-Fi & Bluetooth Manually:** Even when testing in **Airplane Mode** (zero cellular/internet), manually turn **both Wi-Fi and Bluetooth ON**. Modern Android / Nearby Connections policies prohibit apps from toggling these radios silently; the **Peers** tab shows a warning banner with OS settings shortcuts if either radio is off.
6. **Join the Mesh:** Open the **Peers** tab, set a short **Local Alias** (saved automatically in `SharedPreferences`), and tap **Start Mesh** on all nearby phones running MeshLink.

---

## 4. OEM Troubleshooting Notes

Aggressive vendor power managers can drop Nearby Connections Wi-Fi/Bluetooth sockets even when permissions and radios are enabled. MeshLink keeps the screen awake (`FLAG_KEEP_SCREEN_ON`) while in **Active** mode, and the following device settings further improve long offline sessions:

- **Realme UI / ColorOS:**
  - *Settings → Apps → App management → MeshLink → Battery usage*: disable **Quick Freeze** (if present) and allow **Foreground/Background activity** (Unrestricted).
  - Lock MeshLink in the **Recents** switcher if switching briefly to other apps.
- **Xiaomi (MIUI / HyperOS):**
  - *Settings → Apps → Manage apps → MeshLink → Battery saver*: choose **No restrictions**.
  - Enable **Autostart** only if keeping the app alive across long standby tests.
- **Samsung (One UI):**
  - *Settings → Apps → MeshLink → Battery*: set to **Unrestricted**.
  - *Settings → Device care → Battery → Background usage limits*: ensure MeshLink is **not** listed under *Sleeping apps* or *Deep sleeping apps*.
- **Connection Recovery (`STATUS_ENDPOINT_IO_ERROR` / 8012):**
  - If two devices clash while connecting simultaneously, MeshLink uses a deterministic alias/node-ID tie-breaker and performs one automatic retry with 1.5–2.5 s jitter. If a peer still stalls, tap **Stop Mesh**, wait ~3 seconds, and tap **Start Mesh** again on both devices.

---

## 5. GitHub Release Publishing Checklist

- [ ] Confirm `versionCode = 1` and `versionName = "1.0.0"` in `app/build.gradle.kts`.
- [ ] Run `gradlew testDebugUnitTest` (verify 100% pass) and `gradlew assembleDebug`.
- [ ] Build and rename the signed release binary to `MeshLink-v1.0.0.apk`.
- [ ] Test a clean sideload on a physical device (uninstall prior debug build first).
- [ ] Verify `.gitignore` excludes `*.jks`, `*.keystore`, `*.apk`, `*.aab`, and `keystore.properties` and none are tracked in Git (`git status`).
- [ ] Create and push the Git tag:
  ```bash
  git tag -a v1.0.0 -m "MeshLink v1.0.0 — Offline MANET Chat"
  git push origin v1.0.0
  ```
- [ ] Open [GitHub Releases](https://github.com/Sudhakar018/meshlink-manet-chat/releases) → **Draft a new release**:
  - Tag: `v1.0.0`
  - Title: `MeshLink v1.0.0`
  - Attach: **`MeshLink-v1.0.0.apk`**
  - Include release notes summarizing features, permissions, manual Wi-Fi/BT requirement, and test status (link to [`docs/03-test-plan-and-results.md`](03-test-plan-and-results.md)).
- [ ] Publish the release and verify the download link in `README.md` resolves correctly.
