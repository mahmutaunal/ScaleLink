# Privacy

ScaleLink is designed to work locally.

- No AlpWare Studio backend is used.
- No account is created.
- No analytics or advertising SDK is included.
- The app does not request permission to read existing Health Connect history.
- Measurements received from a supported scale are written to Health Connect on the Android device.
- Device address/name and user preferences are stored locally using Android DataStore.
- Automatic sync is optional and uses Android companion-device presence, with an exact-device event-driven BLE fallback where needed.

Health Connect and downstream health applications are governed by their own privacy policies and system permissions.
