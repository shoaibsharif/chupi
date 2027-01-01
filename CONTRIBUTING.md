# Contributing to Chupi

Start with the [build guide](docs/build.md) and [architecture overview](docs/architecture.md). Chupi is a Kotlin and Jetpack Compose Android app with a small native speech bridge.

Open [`android/`](android/) in Android Studio. Run the commands in this guide from the repository root. The Android project owns its Gradle wrapper, native build and signing scripts. The [model downloads and checksums](shared/models/) live outside the Android project so another platform can use the same files.

## Report a problem

Use the [issue forms](https://github.com/shoaibsharif/chupi/issues/new/choose). Include the app version, Android version, phone model, keyboard, selected models, mode and whether you used Home or the floating button. For a recognition error, give a **made-up** phrase and the expected and actual text. Mention whether you used automatic language selection.

Remove messages, names, account information, recordings and keys from screenshots and logs. [Report vulnerabilities privately](SECURITY.md).

## Submit a change

1. Fork the repository, create a branch from `main` and follow the [build instructions](docs/build.md#make-a-personal-apk).
2. Keep the change focused. Add a regression test when fixing behavior. If the change affects a permission, provider request or stored field, update the [privacy guide](docs/privacy.md).
3. Run the checks below. For changes to the native bridge, run `./android/scripts/prepare.sh` first.
4. Open a pull request explaining the user-visible effect, how you tested it and anything you could not verify.

```sh
python3 scripts/check-docs.py
(cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease)
```

Pull requests and pushes to `main` run these checks on Linux and produce an unsigned APK. Only a [version tag](docs/build.md#publish-an-android-release) starts the signing and publishing job. Device tests are separate. See [run tests](docs/build.md#run-tests) for the optional speech and local cleanup checks.

## Device checks

Choose the checks relevant to your change. State which ones ran on real hardware and which ran in an emulator.

- Start with microphone access denied, then allow it. Try Home, Stop and Cancel.
- Enable **Chupi floating button** in Accessibility on the signed build. Check for **Ready in other apps** on Home, then tap and hold the waveform in another app to verify the mode picker. Tap once to verify the recording bar.
- Test a Bangla phrase, an English phrase, a name and a number. Try automatic and fixed language choices.
- Focus a normal text field, then switch fields before processing finishes. Confirm insertion targets the active cursor and never presses Send.
- Try a password field, a locked screen and an editor that rejects input.
- Check a short clip, a longer recording, Skip cleanup and the missing-model path.
- Enable Offline only and check the local path in airplane mode. Use synthetic content for any cloud test.
- Check Light, Dark and System appearance and a larger system font.

Keep keystores, passwords, generated native files, model weights, raw recordings and built APKs out of commits.
