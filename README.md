# Techy Share 🚀

> **Fast, Secure & 100% Offline Local File Sharing for Android**

Techy Share is a modern, production-quality Android application designed for high-speed local device-to-device file transfers without reliance on cloud infrastructure, internet connectivity, or external servers.

---

## 📱 Project Identity

- **Application Name:** Techy Share
- **Package ID:** `com.techvisiondz.techyshare`
- **GitHub Repository:** `nnou64396/techy-share`
- **Repository Visibility:** Private
- **Platform:** Android only (Min SDK 26, Target SDK 35 / Compile SDK 35)
- **Programming Language:** Kotlin
- **UI Framework:** Jetpack Compose (Material 3)
- **Author:** `nnou64396`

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

- Repository: `https://github.com/nnou64396/techy-share`
- Target Branch: `main`
- Initial Commit Author: `nnou64396`

---

## ⚙️ GitHub Actions CI/CD Pipeline

Techy Share utilizes an automated GitHub Actions CI pipeline (`.github/workflows/android-ci.yml`) to ensure continuous repository integrity, build stability, and code quality.

### Triggers
- **Push:** Pushes targeting the `main` branch.
- **Pull Requests:** Pull requests targeting `main`.
- **Manual Execution:** `workflow_dispatch` trigger via GitHub Actions UI.

### Automated Validation Tasks
1. **Gradle Wrapper Validation:** Verifies wrapper script integrity and distribution checksums (`gradle/actions/wrapper-validation@v4`).
2. **Repository Integrity Check:** Validates presence of critical project files, directory structure, package ID (`com.techvisiondz.techyshare`), and versioning (`versionName = 1.0`, `versionCode = 1`).
3. **Secret Protection Scan:** Scans committed files against private key and credential patterns using `git ls-files` without logging sensitive values.
4. **Unit Tests:** Executes `./gradlew testDebugUnitTest` and uploads JUnit test reports.
5. **Android Lint:** Executes `./gradlew lintDebug` and uploads HTML, XML, SARIF, and TXT lint reports.
6. **Debug Build:** Compiles the application via `./gradlew assembleDebug`, verifies APK output, and logs APK size.

### Artifact Access
- **Debug APK Artifact:** Downloadable from the GitHub Actions run summary under `techy-share-debug-<commit-sha>` (retained for 7 days).
- **Test & Lint Reports:** Uploaded as `unit-test-reports-<commit-sha>` and `lint-reports-<commit-sha>`.

### Hardware Testing & Release Signing Scope
- **Physical Transport vs. CI:** Automated CI validates code compilation, unit business logic, and Android SDK APIs. Real-world Wi-Fi Direct socket handshakes and Bluetooth RFCOMM hardware operations require physical Android devices and cannot be replaced by headless CI runners.
- **Production Signing:** No production keystore or signing credentials exist in the repository or CI secrets. The pipeline exclusively builds unsigned/debug binaries (`assembleDebug`).

