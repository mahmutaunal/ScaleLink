# Contributing

Thanks for helping ScaleLink support more hardware.

## Development principles

- Keep the app focused on transporting scale measurements to Health Connect.
- Device-specific logic belongs in a driver, not in UI or repositories.
- Never infer a medical/body metric and present it as device-measured data.
- Prefer protocol parsers that are pure Kotlin and unit-testable.
- Add English comments where they clarify protocol bytes, lifecycle behavior, or non-obvious Android constraints. Avoid comments that merely restate code.
- Do not add network dependencies without a design discussion; ScaleLink intentionally has no `INTERNET` permission.

## New scale checklist

1. Document exact manufacturer/model identifiers.
2. Capture/understand the BLE protocol legally and responsibly.
3. Implement `ScaleDriverFactory` and `ScaleDriver`.
4. Emit only values truly provided by the device.
5. Add parser tests with sanitized byte fixtures.
6. Test manual sync on physical hardware.
7. Test automatic sync if claimed.
8. Update `docs/SUPPORTED_DEVICES.md`.

## Pull requests

Keep PRs focused. Explain the test hardware and firmware/app conditions used to validate a driver.
