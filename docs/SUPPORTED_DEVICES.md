# Supported devices

## Xiaomi Mi Smart Scale 2

- Advertising name target: `MI SCALE2`
- Hardware target: XMTZC04HM (weight-only Mi Smart Scale 2)
- Transport: Bluetooth LE GATT
- Health data: weight
- Manual measurement: supported
- Automatic measurement: companion-device presence (exact-address `PendingIntent` fallback where unavailable)
- Status: Supported; manual measurement and Health Connect transfer verified on physical hardware

### Important

Xiaomi reused similar naming across several scale families. `MIBCS`, `MIBFS`, and `MI_SCALE*` advertisements are detected as experimental Xiaomi devices. Only the weight-only `MI SCALE2` / XMTZC04HM path is currently marked Supported.
