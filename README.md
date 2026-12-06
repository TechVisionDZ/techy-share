# Techy Share 🚀

> **Fast, Secure & 100% Offline Local File Sharing for Android**

Techy Share is a modern, production-quality Android application designed for high-speed local device-to-device file transfers without reliance on cloud infrastructure, internet connectivity, or external servers.

---

## 📱 Project Identity

- **Application Name:** Techy Share
- **Package ID:** `com.techvisiondz.techyshare`
- **GitHub Repository:** `TechVisionDZ/techy-share`
- **Repository Visibility:** Public
- **Platform:** Android only (Min SDK 26, Target SDK 35 / Compile SDK 35)
- **Programming Language:** Kotlin
- **UI Framework:** Jetpack Compose (Material 3)
- **Author:** `TechVisionDZ`

---

## 🏗 Architecture & Package Structure

Techy Share follows a clean, lightweight, modular architecture divided into 9 explicit package layers:

```
com.techvisiondz.techyshare/
├── core/             # Theme, colors, typography, formatters, Resource wrapper
├── domain/           # Models (PeerDevice, FileItem, TransferRecord), Repository contracts
├── data/             # In-memory repositories & fake engine implementations
├── connectivity/     # Wi-Fi Direct & Bluetooth transport abstractions & evaluations
├── filetransfer/     # FileTransferEngine interfaces, progress tracking, and session models
├── permissions/      # PermissionManager & state handling for Android 8.0 to 15
├── settings/         # AppSettings, ThemeMode (Dark/Light/System), Language (EN/AR)
├── navigation/       # NavRoutes & NavHost application navigation controller
└── presentation/     # UI screens & components (Home, Send, Receive, History, Settings)
```

---

## ⚡ Connectivity Strategy Evaluation

Techy Share evaluates two offline transfer strategies:

| Feature | Wi-Fi Direct (Primary) | Bluetooth RFCOMM (Secondary) | Google Nearby Connections API |
| :--- | :--- | :--- | :--- |
| **Throughput** | 50 – 300+ Mbps (High Speed) | 1 – 2 Mbps (Low Speed) | Adaptive (High/Medium) |
| **Internet Dependency** | ❌ None (100% Offline) | ❌ None (100% Offline) | ❌ None |
| **Play Services Required** | ❌ NO (Native AOSP) | ❌ NO (Native AOSP) | ⚠️ YES (GMS Dependency) |
| **Primary Use Case** | Large files, photos, videos, APKs | Small files, metadata, fallback | N/A |

### Strategy Decision
1. **Wi-Fi Direct (WifiP2pManager)** is chosen as the **Primary** transport for maximum throughput without Play Services lock-in.
2. **Bluetooth RFCOMM** is chosen as the **Secondary** transport for low-power pairing, fallback, and small payload transfers.

---

## 🎨 Visual Identity & Design System

The application implements a premium, modern Android Material 3 design system:

- **Primary:** `#0B4021` (Forest Green)
- **Forest:** `#062813` (Deep Dark Forest)
- **Background:** `#080D0A` (Near-Black Background)
- **Surface:** `#111A14` (Dark Surface Container)
- **Accent:** `#36D98A` (Bright Mint Accent)
- **White:** `#FFFFFF`

### Internationalization & Theme Support
- **Dark Theme & Light Theme:** User configurable or System default.
- **RTL & LTR Support:** Full translations in **Arabic (`ar`)** and **English (`en`)**.

---

## 🛡 Security & Offline Guarantees

Techy Share strictly adheres to local-first Android security principles:
- **No Internet Permission:** `android.permission.INTERNET` is **omitted** from `AndroidManifest.xml`.
- **Zero Cloud Infrastructure:** No Firebase, Supabase, Cloudflare, or remote analytics/ads SDKs.
- **No User Accounts:** No sign-in or data collection required.

---

## 🖥 Initial Implemented Screens

1. **Home Screen:** Prominent **SEND FILES** and **RECEIVE FILES** action cards, live connection status section, and quick activity preview.
2. **Send Screen:** File selection placeholder, nearby device scanner, and peer discovery list with Wi-Fi / Bluetooth tags.
3. **Receive Screen:** Receiving radar pulse animation, visibility toggle, and QR code / PIN connection placeholder.
4. **Transfer History Screen:** Filtered tabs (All, Sent, Received), transfer statistics, and clear history action.
5. **Settings Screen:** Device name configuration, preferred transport selection, appearance mode, language selector, and offline guarantee panel.

---

## 🛠 Build & Testing Instructions

### Requirements
- JDK 17
- Android SDK 35
- Gradle 9.6

### Gradle Tasks
```bash
# Build Debug APK
./gradlew assembleDebug

# Run Unit Tests
./gradlew testDebugUnitTest

# Run Android Lint
./gradlew lintDebug
```

---

## 📜 Git Repository Status

- Repository: `https://github.com/TechVisionDZ/techy-share`
- Target Branch: `main`
- Initial Commit Author: `TechVisionDZ` (Original author account renamed to `TechVisionDZ`)

---

## ⚙️ GitHub Actions CI/CD Pipeline & Repository Governance

Techy Share enforces an automated GitHub Actions CI pipeline (`.github/workflows/android-ci.yml`) and code governance rules (`.github/CODEOWNERS`) to guarantee repository integrity, build stability, security, and quality gates.

### Triggers
- **Push:** Pushes targeting the `main` branch.
- **Pull Requests:** Pull requests targeting `main`.
- **Manual Execution:** `workflow_dispatch` trigger via GitHub Actions UI.

### Automated Quality Gates
1. **Gradle Wrapper Validation:** Verifies wrapper script integrity and distribution checksums (`gradle/actions/wrapper-validation@v4`).
2. **Repository Integrity Check:** Validates presence of critical project files, directory structure, package ID (`com.techvisiondz.techyshare`), and versioning (`versionName = 1.0`, `versionCode = 1`).
3. **Secret & Credential Protection Scan:** Scans tracked files against private key headers, cloud tokens (AWS, GitHub PATs, Google API keys), webhooks, and forbidden credential-bearing filenames (`*.jks`, `*.keystore`, `.env`, `google-services.json`).
4. **Unit Tests Quality Gate:** Executes `./gradlew testDebugUnitTest` (26 unit tests). Fails CI if any test fails.
5. **Android Lint Quality Gate:** Executes `./gradlew lintDebug` with strict error enforcement (`abortOnError = true`). Fails CI on any unhandled lint error.
6. **Debug Build Verification:** Compiles the application via `./gradlew assembleDebug`, verifies APK existence, and logs APK size.

### Pull Request & Governance Expectations
- **Branch Protection:** All changes targeting `main` should be submitted via Pull Requests.
- **Required Status Checks:** PRs must pass the `Build & Validate Android App` CI workflow before merging.
- **Code Ownership:** Code reviews are governed by `.github/CODEOWNERS` (`@TechVisionDZ`).
- **No Force Pushes:** Direct force pushes to `main` are strictly prohibited.

### Versioning & Signing Policy
- **Versioning Policy:** Version numbers (`versionName = 1.0`, `versionCode = 1`) are locked to official milestone tags and incremented strictly during release preparation.
- **Signing Keystore Policy:**
  - Debug builds (`assembleDebug`) do **not** require a production signing keystore.
  - Production signing credentials or private keystores must **NEVER** be committed to the repository or exposed in CI logs.
  - Production release signing will be configured out-of-band when preparing official production releases.

### Hardware Testing Disclaimer
- **Physical Transport vs. CI:** Automated CI validates code compilation, unit business logic, ECDH/AES-GCM crypto routines, and Android SDK APIs. Real-world Wi-Fi Direct socket handshakes and Bluetooth RFCOMM hardware operations require physical Android devices and cannot be replaced by headless CI runners.

