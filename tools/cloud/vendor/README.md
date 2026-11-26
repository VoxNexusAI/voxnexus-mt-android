# Device Streaming ADB forwarder

Unmodified `demo_adb_forwarder.py` from Google's `skills` repository, Apache License 2.0 (see `LICENSE`).

- Upstream: https://github.com/google/skills/blob/4fcf030/skills/cloud/developer-device-platform-basics/scripts/demo_adb_forwarder.py
- SHA-256: `18350813d59f437bd7e359aef1571798428ec577b887ac1e4f530d81c8461eea`

It opens a local port that tunnels the ADB protocol to a Device Streaming session and then runs
`adb connect localhost:<port>`. `run_device.py` starts it with Application Default Credentials
(`GOOGLE_APPLICATION_CREDENTIALS`), so no token appears on a command line.
