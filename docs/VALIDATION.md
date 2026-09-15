# Validation status

This source package was prepared for AlpWare Studio with a reproducible GitHub CI path.

## Completed in the delivery environment

- Xiaomi weight-frame parser compiled with Kotlin/JVM and validated against an 82.40 kg history fixture.
- Xiaomi Mi Smart Scale 2 manual measurement and Health Connect transfer were verified on physical hardware.
- English and Turkish string resources have identical key sets.
- All Android XML resources parse successfully.
- Source tree was checked for unresolved implementation markers.
- Health Connect record constructors and metadata APIs were matched to the stable `androidx.health.connect:connect-client:1.1.0` API.
- Build configuration follows AGP 9 built-in Kotlin requirements.
- Automatic-session unit tests cover timeout cleanup, permission failure, repeated events, cooldown, successful disconnect, and API-version routing.
- `testDebugUnitTest` passes in the delivery environment.

## Requires Android/physical-hardware validation

The delivery environment does not have access to the maintainer's physical Xiaomi Mi Smart Scale 2 for this change. The manual path remains verified; the following Automatic Sync release gates still require representative hardware:

1. GitHub Actions / Android Studio completes `testDebugUnitTest` and `assembleDebug`.
2. Companion association succeeds and Automatic Sync wakes from a killed/idle process on representative API 31–35 and API 36+ devices.
3. The exact-address `PendingIntent` fallback is verified on a device where companion presence is unavailable.
4. The Health Connect permission rationale opens correctly on Android 13 and Android 14+.
5. A release APK is signed with AlpWare Studio's private signing key and installed on a clean device.

Automatic Sync should not be described as hardware-verified across Android versions until those background-presence checks pass.
