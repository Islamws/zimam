# Zimam (زِمام)

Control a Hisense Vidaa TV and a Haier air conditioner from the phone, over the local
network only. No account, no cloud, no internet.

## What it talks to

| Device | Transport | What the app does |
|---|---|---|
| Hisense / Vidaa TV | MQTT 3.1.1 over TLS, port 36669 | discovery (UDP 36671 + SSDP), PIN pairing, remote keys, volume, inputs |
| Haier smart AC (uSDK / eSDK, plaintext) | TCP 56800, EPP frames in an 80-byte envelope | discovery by scanning the LAN, read state, power/mode/temperature/fan/swing |

Both protocol layers were written from the public reverse-engineering work in
`tombabolewski/vidaa-control`, `warrenrees/pyvidaa`, `us3r/haier_local` and
`zheng59/haier-esdk-local` (all MIT). No code is copied from them; the wire formats are.

## Not shipped on purpose

The Vidaa phone app authenticates with a client certificate (`VidaaAppAndroidV01`) that
belongs to Hisense's official app. This app does not include it. A TV whose firmware
requires mutual TLS will refuse the connection; the app says so on screen instead of
working around it.

A Haier unit whose Wi-Fi module speaks the newer encrypted LAN protocol (port 12334, key
fetched once from a Haier account) is not supported here. The app detects that case and
says so.

## Failure reporting

Every action that can fail reports the step it failed at and the underlying message, so a
dead button never looks like a dead app: connect → TLS → MQTT → subscribe → command.

## Build

GitHub Actions builds a release APK on every push to `main` and uploads
`zimam-<run number>.zip` to the `apk` release.

The update signing key is not in this repository. It is held in the repository secrets
`KEYSTORE_B64` and `KEYSTORE_PASSWORD`, decoded into a temporary file during the build, so
nothing in the tree can sign a build that installs over an existing one.

## Untested on hardware

The author has no Vidaa TV and no Haier unit, so the wire layers are covered by unit tests
(packet encoding, credential derivation against a published test vector, frame layout) but
never against a real device.
