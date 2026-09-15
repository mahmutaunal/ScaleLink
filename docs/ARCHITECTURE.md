# Architecture

ScaleLink is intentionally small. It uses unidirectional state flow, constructor-based dependency injection, Kotlin coroutines/Flow, and clear platform boundaries without introducing framework-heavy abstraction layers.

## Layers

### UI
Jetpack Compose screens observe immutable `AppUiState` from `MainViewModel`. UI code never performs BLE or Health Connect operations directly.

### Application coordination
`ScaleRepository` coordinates discovery, selected drivers, duplicate filtering, and Health Connect writes. `SettingsRepository` persists non-health configuration with DataStore.

### Scale driver API
`ScaleDriverFactory` identifies compatible BLE advertisements. `ScaleDriver` owns the device-specific connection and protocol. Drivers emit `ScaleMeasurement` and never depend on Health Connect.

### Health Connect
`HealthConnectRepository` is the sole Health Connect boundary. It maps only non-null, device-reported fields and attaches `Device.TYPE_SCALE` metadata.

## Automatic sync

Automatic sync is opt-in and event-driven. `AutomaticSyncManager` creates an exact-address companion association and delegates idle presence detection to Android. `ScaleCompanionDeviceService` is system-bound only when the saved scale appears; it opens one short GATT measurement session and becomes eligible for cleanup when the scale disappears.

- API 36+ uses `ObservingDevicePresenceRequest` and `onDevicePresenceEvent`.
- API 31–35 uses the address-based compatibility presence callbacks.
- Devices without companion-presence support use an exact-MAC `BluetoothLeScanner` `PendingIntent`; a unique WorkManager job hosts the short fallback session.
- A session is limited to 45 seconds, repeated presence events are coalesced, and GATT is disconnected in `finally` on success, failure, timeout, or cancellation.
- The last successful measurement fingerprint is persisted only for duplicate-write protection.

Disabling Automatic Sync stops both presence mechanisms, cancels fallback work, and disconnects an active automatic session. There is no started/foreground service, persistent notification, app-level continuous scan, idle GATT connection, or network dependency.

## Security / privacy decisions

- No `INTERNET` permission
- No analytics SDK
- No crash-reporting SDK
- No account or token storage
- No reading of existing Health Connect records
- Health measurements are not retained as a long-term app database

## Extensibility rule

A new scale should normally require:

1. one protocol parser/library,
2. one driver/factory,
3. parser tests,
4. one supported-device documentation update.

Shared BLE or UI infrastructure should not contain manufacturer-specific branches.
