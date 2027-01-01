# Build and test Chupi

[Back to Chupi](../README.md) · [Architecture](architecture.md) · [Contributing](../CONTRIBUTING.md)

For an ordinary installation, [download the release APK](install.md). Run the commands from the repository root on macOS or Linux. In Android Studio, open the `android/` folder.

## Prerequisites

- JDK 17, Git, Bash, curl, `shasum` and Rust stable through rustup
- Android SDK with command-line tools, platform tools, platform 36, Build Tools 36.0.0 and NDK 27.1.12297006
- `ANDROID_HOME` pointing at your SDK and `JAVA_HOME` pointing at JDK 17
- An ARM64 Android 13+ phone or emulator for device tests

Use Android Studio’s SDK Manager or install the SDK packages on the command line.

```sh
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
  "platform-tools" "platforms;android-36" "build-tools;36.0.0" "ndk;27.1.12297006"
```

## Make a personal APK

```sh
git clone https://github.com/shoaibsharif/chupi.git
cd chupi
./android/scripts/prepare.sh
(cd android && ./gradlew :app:assemblePersonal)
```

The output is `android/app/build/outputs/apk/personal/app-personal.apk`. Open it on a trusted test device or install it with the Android SDK. Use a device that does not already have the public release. Personal builds use your local debug certificate and cannot replace a release signed by a different key.

[The preparation script](../android/scripts/prepare.sh) checks out a pinned TinyASR revision inside `android/.work`, builds the Rust library for `aarch64-linux-android` and links the JNI bridge. The [shared download script](../shared/models/fetch.sh) fetches four compressed model files from a pinned revision and verifies [their SHA-256 digests](../shared/models/models.sha256). The Android build expands the gzip assets. Run preparation again after changing native code, the pinned revision or model files. Avoid editing the generated checkout.

| Task | Output or purpose |
| --- | --- |
| `:app:assembleDebug` | A debuggable APK for development |
| `:app:assemblePersonal` | Optimized APK signed with the local debug certificate |
| `:app:assembleRelease` | Optimized unsigned APK for a release maintainer |
| `:app:testDebugUnitTest` | JVM tests for settings, language handling, cleanup and editor rules |
| `:app:lintDebug` | Android lint report in `android/app/build/reports` |

## Run tests

```sh
(cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug)
python3 scripts/check-docs.py
```

With one isolated ARM64 test device connected, run the instrumented tests.

```sh
(cd android && ./gradlew :app:connectedDebugAndroidTest)
```

The core tests cover the Keystore and bundled speech models. Speech fixture tests skip when their audio files are missing. On macOS, install the Piya and Samantha system voices and FFmpeg. The following script generates temporary speech samples in both languages, runs the tests and removes the samples. The optional flag enables a real Qwen3 0.6B download and local generation.

```sh
./android/scripts/test-speech.sh -Pandroid.testInstrumentationRunnerArguments.testQwen=yes
```

These tests do not need a cloud API key. Synthetic audio checks recognition and language choice on known phrases. It cannot predict accuracy for a particular speaker. See the [device checklist](../CONTRIBUTING.md#device-checks) for manual checks.

## Publish an Android release

The [Android workflow](../.github/workflows/android.yml) tests and builds an unsigned APK on pull requests, pushes to `main`, and manual runs. Only pushing a stable version tag publishes a release.

1. Increment `versionCode` and set `versionName` in [the app build file](../android/app/build.gradle.kts). Use a version such as `0.1.6`.
2. Add the matching section to the [changelog](../CHANGELOG.md). GitHub uses its contents as the release notes. Use absolute links so they work on the release page.
3. Land the changes on `main` and verify the build. Check the app on a clean device and test an update over the previous signed version.
4. Tag the verified commit with `v` followed by the exact version name. Push only that tag. For example, run these commands with the next unused version at the verified commit.

```sh
version=0.1.6
git tag -a "v$version" -m "Chupi $version"
git push origin "refs/tags/v$version"
```

The signing job checks the APK identity and signing certificate, then publishes `Chupi-arm64.apk` and `Chupi-arm64.apk.sha256` to [GitHub Releases](https://github.com/shoaibsharif/chupi/releases). The download links depend on those filenames. [Verify both downloads](install.md#verify-the-download) after publication. Use a new version for changes to a published release.

### Configure signing

Under **Settings → Environments**, restrict `android-release` to tags matching `v*.*.*`. Anyone who can push these tags could change the workflow that reads the signing secrets. Before granting write access, [restrict creation, updates and deletion of release tags](https://docs.github.com/en/repositories/configuring-branches-and-merges-in-your-repository/managing-rulesets/available-rules-for-rulesets) to trusted maintainers.

Store both secrets in the `android-release` environment. `CHUPI_KEYSTORE_BASE64` holds the base64-encoded release keystore with alias `chupi`. `CHUPI_KEYSTORE_PASSWORD` holds its password. Keep an independent backup of the original signing key and password. Android updates depend on this signing identity.

## Sign a release locally

Use these steps to test an upgrade before tagging. Local signing leaves GitHub Releases unchanged.

1. Set `CHUPI_KEYSTORE` to the path of your private keystore. The default key alias is `chupi`. Set `CHUPI_ALIAS` to override it.
2. Leave `CHUPI_LINEAGE` unset for `sh.shoaib.chupi`. The original package used a separate signing history. Only set this variable for a package with an existing key rotation.
3. Build the unsigned APK and run [the signing script](../android/scripts/sign-release.sh). Enter the keystore password at the prompt.

```sh
(cd android && ./gradlew :app:assembleRelease)
./android/scripts/sign-release.sh
(cd dist/release && shasum -a 256 -c Chupi-arm64.apk.sha256)
```

The script runs [apksigner](https://developer.android.com/tools/apksigner), prints the certificate fingerprint and checks 16 KB ZIP alignment. Compare the signing certificate to the [published fingerprint](install.md#verify-the-download).

## Common build problems

| Symptom | Fix |
| --- | --- |
| Missing native library or offline files | Run `./android/scripts/prepare.sh` from the repository root. |
| Android compiler is missing | Check `ANDROID_HOME` and the exact side-by-side NDK version. |
| Model checksum fails | Check the connection and retry. Keep the pinned hashes in place. |
| Unsupported ABI | Use a 64-bit ARM device. The APK does not include x86 libraries. |
| Package signature conflict | Use a separate emulator for development. [Check update compatibility](install.md#update-an-existing-install) before removing a previous install. |
