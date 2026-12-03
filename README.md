<div align="center">

# AetherNet+

### Exploring resilient communication between nearby Android devices.

An Android mesh networking project bringing together local discovery, adaptive transport selection, messaging, and file transfer in a native Compose interface.

![Platform](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?logo=kotlin&logoColor=white)
![UI](https://img.shields.io/badge/UI-Jetpack_Compose-4285F4?logo=jetpackcompose&logoColor=white)
![Minimum SDK](https://img.shields.io/badge/min_SDK-28-334155)
![Status](https://img.shields.io/badge/status-in_development-F59E0B)

[Overview](#overview) · [Capabilities](#capabilities) · [Architecture](#architecture) · [Getting started](#getting-started) · [Configuration](#configuration) · [Development](#development)

</div>

---

## Overview

AetherNet+ explores how Android devices can discover peers, exchange messages, and move files across several local wireless transports. The application combines a native interface with routing, connection management, local persistence, telemetry, and adaptive network logic.

The project also includes REST and WebSocket clients for account services and cloud synchronization. Local mesh communication and cloud connectivity are distinct parts of the design: account and cloud features require compatible external services.

> **Project status:** This repository is under development. The capabilities below describe code present in the project, rather than a guarantee that every path is complete or validated on physical devices.

## Capabilities

| Area | Included components |
| :--- | :--- |
| **Peer discovery** | Discovery controls, peer identity, friend-aware discovery, and device capability detection. |
| **Wireless connectivity** | Transport implementations for Wi-Fi Direct, Wi-Fi Aware, Bluetooth Classic, Bluetooth LE, Nearby Connections, and hotspot connectivity. |
| **Messaging** | Conversation screens, message persistence, delivery and retry components, and store-and-forward logic. |
| **File transfer** | Chunking, adaptive chunk sizing, pause/resume interfaces, reconnection handling, and retry policies. |
| **Routing** | Adaptive route scoring and modules named for AODV, OLSR, and BATMAN routing approaches. |
| **Adaptive networking** | Kotlin heuristics and Q-table logic for transport quality, energy use, mobility, and network anomalies. |
| **Monitoring** | Network statistics, telemetry aggregation, node profiles, and mesh visualization screens. |
| **Accounts and cloud** | Authentication, registration, session storage, REST clients, WebSocket chat, and synchronization components. |
| **Native interface** | Jetpack Compose screens for discovery, messaging, friends, home, mesh monitoring, and settings. |

Transport availability depends on the device hardware, Android version, granted permissions, and, for Nearby Connections, Google Play services.

## Architecture

The following diagram summarizes the main responsibilities in the codebase.

```mermaid
flowchart TD
    UI[Compose screens and ViewModels] --> APP[Repositories and application services]
    APP --> LOCAL[Room database and local preferences]
    APP --> CLOUD[REST and WebSocket clients]
    APP --> MESH[Discovery, messaging, and file transfer]
    MESH --> ROUTING[Routing and network orchestration]
    ROUTING --> TRANSPORT[Transport management]
    TRANSPORT --> WIFI[Wi-Fi Direct / Wi-Fi Aware / Hotspot]
    TRANSPORT --> BT[Bluetooth Classic / BLE]
    TRANSPORT --> NEARBY[Nearby Connections]
    AI[Adaptive intelligence and telemetry] -.-> ROUTING
    AI -.-> TRANSPORT
```

Hilt wires dependencies across the application. Coroutines and Flow support asynchronous work and observable state; Room stores messages, peers, routes, and synchronization data.

### Technology stack

| Layer | Technologies |
| :--- | :--- |
| Language | Kotlin 2.1.0; JVM target 17 |
| Interface | Jetpack Compose, Material 3, Navigation Compose |
| Dependency injection | Hilt, KSP |
| Persistence | Room, DataStore, encrypted preferences components |
| Networking | Retrofit, OkHttp, Kotlin serialization, Google Nearby |
| Concurrency | Kotlin coroutines and Flow |
| Build | Gradle wrapper 8.13; Android Gradle Plugin 8.9.1 |
| Android configuration | Minimum SDK 28; compile SDK 36; target SDK 35 |

### Repository map

```text
AetherNet5/
├── app/
│   └── src/
│       ├── main/
│       │   ├── java/com/aethernet/
│       │   │   ├── ai/             # Adaptive intelligence and advice
│       │   │   ├── auth/           # Sessions and authentication clients
│       │   │   ├── data/           # Database, repositories, cloud clients
│       │   │   ├── di/             # Hilt dependency providers
│       │   │   ├── discovery/      # Peer discovery
│       │   │   ├── filetransfer/   # File transfer and chunking
│       │   │   ├── routing/        # Routing algorithms and route state
│       │   │   ├── security/       # Crypto, keys, and secure channel code
│       │   │   ├── transport/      # Local wireless transports
│       │   │   └── ui/             # Compose screens and ViewModels
│       │   └── res/               # Android resources and XML configuration
│       ├── test/                  # Local JVM tests
│       └── androidTest/           # Device instrumentation tests
├── gradle/                        # Wrapper and dependency version catalog
├── build.gradle.kts
└── settings.gradle.kts
```

The `_backup_20251127_033745/` directory is a historical snapshot. The root Gradle project includes the active `:app` module.

## Getting started

### Prerequisites

- Android Studio with support for the project's Android Gradle Plugin.
- JDK 17 and Android SDK Platform 36.
- Internet access for the initial Gradle and dependency downloads.
- An Android device running Android 9 / API 28 or newer. Use two compatible physical devices to investigate peer discovery and local wireless communication.

### Clone and open

```bash
git clone https://github.com/Drekbutnumb/aethernet-source.git
cd aethernet-source
```

Open the repository root in Android Studio, select JDK 17 for Gradle, install any requested SDK components, and sync the project. Configure the Android SDK location through Android Studio or an untracked `local.properties` file.

### Build a debug APK

From the repository root on Linux or macOS:

```bash
bash ./gradlew :app:assembleDebug
```

On Windows:

```powershell
.\gradlew.bat :app:assembleDebug
```

After a successful build, the APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Run the `app` configuration from Android Studio, or install on a connected device with:

```bash
bash ./gradlew :app:installDebug
```

The debug variant uses application ID `com.aethernet.debug`; the release configuration uses `com.aethernet`.

## Configuration

### Backend connections

Review these files before using account or cloud features:

| Configuration | File | Current value |
| :--- | :--- | :--- |
| Authentication API | [`AuthModule.kt`](app/src/main/java/com/aethernet/di/AuthModule.kt) | `https://api.aethernet.com/` |
| Cloud REST API | [`CloudModule.kt`](app/src/main/java/com/aethernet/di/CloudModule.kt) | `http://10.0.2.2:8081/` |
| Chat WebSocket | [`CloudModule.kt`](app/src/main/java/com/aethernet/di/CloudModule.kt) | `ws://10.0.2.2:8081/ws/chat` |

These values are configuration in the source, not confirmation that a hosted backend is available. Backend services are not supplied by the Android `:app` module.

`10.0.2.2` is configured for Android emulator access to a host service. For a physical device, configure a reachable server address. The [network security configuration](app/src/main/res/xml/network_security_config.xml) permits cleartext traffic for `localhost` and `10.0.2.2`; other hosts require HTTPS unless the development configuration is deliberately adjusted.

### Hotspot credentials

There is no shared hotspot password in the source. The legacy fallback creates a fresh password when one is not supplied; modern Android uses the credentials assigned by `LocalOnlyHotspot`. Caller-supplied credentials stay runtime inputs. No `.env` file is needed by the Android build; SDK paths and signing credentials belong in untracked local configuration.

### Device permissions

The [manifest](app/src/main/AndroidManifest.xml) declares permissions for wireless discovery, Bluetooth, nearby Wi-Fi devices, location, foreground services, notifications, camera, and media access. Runtime grants and feature availability vary by Android version. Enable the wireless radios and grant the permissions requested by the app when testing discovery.

An emulator can help inspect screens and backend requests. Validate wireless transport behavior on compatible physical devices.

## Development

### Checks

```bash
# Local JVM tests
bash ./gradlew :app:testDebugUnitTest

# Android lint
bash ./gradlew :app:lintDebug

# Instrumentation tests with a connected device or emulator
bash ./gradlew :app:connectedDebugAndroidTest
```

The checked-in test classes are starter examples. They do not establish mesh delivery reliability, transport interoperability, or security coverage. Build and device behavior should be verified in your own environment.

### Implementation notes

- The adaptive intelligence engine uses Kotlin heuristics and Q-tables; it does not require a large language model service.
- Security code includes AES-GCM, key exchange, signing, and secure channel components. However, `CryptoManager.encrypt()` and `decrypt()` currently return their input unchanged. Encryption across application paths requires review and validation before making end-to-end security claims.
- Historical backups and some compatibility files coexist with the active source. Package declarations can differ from physical directory names.
- Release builds enable code and resource shrinking. Signing and distribution require a separate release setup.

### Current limits and next steps

This is an Android networking prototype with substantial implementation modules, rather than a validated production mesh. The checked-in tests are starter examples. Establish a reproducible build, replace the documented pass-through crypto paths, and test discovery, reconnects, delivery, and transfer recovery across physical devices before making reliability or encryption guarantees.

### Contributing

Keep changes focused and use a feature branch. For networking changes, include the Android version, device models, enabled transports, granted permissions, and steps used to reproduce the behavior. Separate observations from expected behavior, and include relevant logs with personal data removed.

---

<div align="center">

**AetherNet+** · Native Android interfaces. Adaptive local networking. Connected peers.

</div>
