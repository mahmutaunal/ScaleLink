# ScaleLink

**ScaleLink** is a privacy-first Android bridge that transfers measurements from supported Bluetooth smart scales to **Health Connect**. It is developed by **AlpWare Studio**, is fully open source, has no account system, no ads, no analytics, and no backend.

> One job, done well: **Bluetooth scale → ScaleLink → Health Connect → compatible health apps (including Samsung Health).**

## Highlights

- In-app Bluetooth LE discovery and scale setup
- Manual measurement flow
- Opt-in event-driven automatic sync through Android companion-device presence
- Health Connect write integration with source-device metadata
- Driver-based architecture for adding more scale families without coupling protocol code to UI or Health Connect
- English and Turkish localization
- Light, dark, and system themes
- One UI-inspired, thumb-friendly Compose interface
- No cloud storage; successful measurements are written directly to Health Connect

## Supported devices

| Device | Data | Manual | Automatic | Status |
|---|---|---:|---:|---|
| Xiaomi Mi Smart Scale 2 (`MI SCALE2`, XMTZC04HM) | Weight | ✅ | ✅* | ✅ Supported |

`*` On Android 12+, Automatic Sync associates the saved scale through Android's Companion Device Manager. Android watches for that exact device and binds ScaleLink only while it is present. Devices without companion-presence support use an exact-address `PendingIntent` BLE scan fallback. Neither path uses a permanent foreground service, persistent notification, continuous app-level scan, network, or idle GATT connection. Manual measurement and Health Connect transfer have been verified with a physical XMTZC04HM.

ScaleLink **does not fabricate health metrics**. If a scale only reports weight, ScaleLink writes only weight.

## Requirements

- Android 9 (API 28) or newer
- Bluetooth Low Energy
- Health Connect available/configured on the device
- On Android 14+, Health Connect is built into the system

## Build

The project uses:

- Kotlin 2.4.20
- Android Gradle Plugin 9.4.0
- compileSdk 37 / targetSdk 37
- Jetpack Compose BOM 2026.09.00
- Health Connect 1.1.0 stable
- Java 21

Open the project with a current Android Studio installation and sync Gradle, or run:

```bash
gradle assembleDebug
```

Release builds enable R8 and resource shrinking. Signing credentials are deliberately not committed; configure your own release signing before distributing a signed APK.

## Health Connect permissions

ScaleLink requests **write-only** access and asks at runtime only for the record types required by the currently selected scale. It does not request permission to read your existing health history. The mapping infrastructure supports:

- Weight
- Body fat percentage
- Lean body mass
- Bone mass
- Body water mass
- Basal metabolic rate

A device driver may expose only a subset of these values.

## Architecture

See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md). The key rule is that device-specific BLE drivers output a neutral `ScaleMeasurement`; only the Health Connect layer knows how that model maps to Android health records.

```text
Bluetooth scale
      ↓
ScaleDriver
      ↓
ScaleMeasurement
      ↓
ScaleRepository
      ↓
HealthConnectRepository
      ↓
Health Connect
```

## Adding a scale

Implement `ScaleDriverFactory` + `ScaleDriver`, keep protocol parsing deterministic and unit-testable, and never modify shared infrastructure solely to accommodate one model. See [`CONTRIBUTING.md`](CONTRIBUTING.md).

## Privacy

ScaleLink does not operate a server and does not transmit measurements to AlpWare Studio. See [`PRIVACY.md`](PRIVACY.md).

## Validation

See [`docs/VALIDATION.md`](docs/VALIDATION.md) for what was statically verified and which physical-device/release gates must still pass before the Xiaomi driver is marked stable.

## Distribution note

This repository is designed for open-source/GitHub distribution. Health Connect use and store policies can change; maintainers should re-review the current distribution policy before publishing to an app store.

## License

Apache License 2.0. See [`LICENSE`](LICENSE).

## Credits

Publicly documented protocol behavior from the broader open-source smart-scale community, including the openScale project, was useful for validating Xiaomi BLE protocol facts. ScaleLink contains an independently structured implementation and does not include openScale source code. See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
