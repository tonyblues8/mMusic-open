# mMusic Releases

This repository contains **release artifacts only** for mMusic, an Android audio/video player.

- Source code and development documentation are maintained in a private repository.
- This public repository contains only this README, the LICENSE, and GitHub Release assets (APK + SHA-256).

## Download

- Latest release: https://github.com/tonyblues8/mMusic-releases/releases/latest
- Choose the `mMusic-<version>.apk` asset.
- Android 8.0 (API 26) or newer is required.

## Verify the APK

Each release provides `mMusic-<version>.apk.sha256`.

```sh
shasum -a 256 mMusic-<version>.apk
```

Compare the output with the `.sha256` asset. The APK is signed; Android verifies the signing certificate when installing an update.

## Notes

- This repository does not contain source code, credentials, server configuration, or development notes.
- No build artifacts other than the APK and its checksum are published here.
