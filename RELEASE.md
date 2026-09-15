# Release checklist

1. Update `versionCode`, `versionName`, and `CHANGELOG.md`.
2. Run `gradle clean testDebugUnitTest assembleDebug`.
3. Validate Health Connect permissions on a physical device.
4. Validate manual Xiaomi Mi Smart Scale 2 measurement.
5. Validate automatic sync with app backgrounded and screen off/on.
6. Build a release APK with a private signing configuration that is **not** committed.
7. Verify APK signature and installability.
8. Create a signed Git tag and GitHub Release; attach APK and checksums.
