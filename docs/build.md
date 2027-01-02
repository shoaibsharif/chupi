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

### Replay dictionary mistakes

Add a synthetic example to [dictionary-cases.json](../android/app/src/test/resources/dictionary-cases.json). Use `dictionary` for the preferred spelling, `raw` for what speech returned, `proposal` for the optional cleanup response and `expected` for the final text. A `heardAs` object maps misheard phrases to saved spellings. Set `rejected` to `true` if Natural should reject the proposal. Leave out private transcripts, keys and recordings.

```sh
(cd android && ./gradlew :app:testDebugUnitTest --tests '*DictionaryTest' --tests '*CloudModelTest')
```

To exercise the bundled recognizer on an isolated ARM64 device, run the following command from macOS. It compares recognition with and without hints on the same generated samples, then checks the dictionary result. The examples cover a name alone, a name in a sentence, a taught mishearing and a different name that must remain distinct.

```sh
./android/scripts/test-speech.sh -Pandroid.testInstrumentationRunnerArguments.class=sh.shoaib.chupi.DictionarySpeechTest
```

### Evaluate vocabulary accuracy

Run the [synthetic corpus](../android/app/src/test/resources/vocabulary.json) locally. It expands templates into 400 examples including controls, ambiguous names, absent words and simulated proposals. The examples are regression tests tuned alongside the matcher. They do not estimate accuracy in the field.

```sh
./android/scripts/evaluate-vocabulary.sh
```

The report in `android/app/build/reports/vocabulary.json` separates speech, automatic corrections, proposed spellings and accepted cleanup. Each targeted row checks for one exact whole term, including capitalization, after Unicode normalization. Candidate recall measures whether the reviewer could select the expected term after automatic changes. Rows without a `term` are controls. Word error rate divides word insertions, deletions and substitutions by the total reference words, ignoring punctuation and case. Row numbers start at one. JVM preparation time includes dictionary construction and request formatting. It excludes model inference.

The `alwaysYes` stress test approves every eligible suggestion. The synthetic suite also runs `simulatedCloudAlwaysYes` through the app's cloud request builder and response parser with an interceptor that replies locally. The suite fails if the results differ or a control changes. These scores measure the safeguards under deliberately permissive review. They do not measure a model's decisions.

On an isolated Android test install with no writing model, run [SpellingSessionTest](../android/app/src/androidTest/java/sh/shoaib/chupi/SpellingSessionTest.kt) to check reprocessing with a simulated provider, cloud sharing off, an invalid response, Dictionary only and Verbatim.

```sh
(cd android && ./gradlew :app:connectedDebugAndroidTest \
  '-Pandroid.testInstrumentationRunnerArguments.class=sh.shoaib.chupi.SpellingSessionTest')
```

To evaluate a private replay, put anonymized examples in a JSON file outside the repository. Each example can override `dictionary`, add `heardAs`, or include a recorded spelling decision (`review`, such as `YES` or `YES NO`), grammar `proposal`, `cleanupMs`, `inputTokens`, `outputTokens`, `speaker` and `accent`. Use anonymous labels because slice names appear in the report. Only rows with proposals contribute to the replay comparison. Missing usage or model timing stays null.

```json
{
  "dictionary": "শোয়াইব\nFarzana",
  "examples": [
    {"raw":"আমার নাম সোয়াইপ","expected":"আমার নাম শোয়াইব","term":"শোয়াইব"},
    {"raw":"ডান দিকে সোয়াইপ করো","expected":"ডান দিকে সোয়াইপ করো"},
    {"raw":"Call Farjana","expected":"Call Farzana","term":"Farzana","review":"YES","proposal":"Call Farzana."}
  ]
}
```

```sh
./android/scripts/evaluate-vocabulary.sh /path/to/replay.json
```

The replay writes `android/app/build/reports/vocabulary-replay.json`. To generate a replay from real TinyASR inference, use one isolated ARM64 Android test device, Python 3, FFmpeg and the Piya, Samantha, Aman and Karen system voices on macOS. The [speech fixtures](../android/app/src/androidTest/assets/vocabulary-speech.json) use synthesized Bangla and English at different speeds. The script runs each clip with and without hints, compares Android and JVM results, and removes generated audio. Gradle test logs and `android/app/build/reports/synthetic-speech.json` retain the synthetic transcripts.

```sh
./android/scripts/evaluate-speech.py
```

**Optional paid test.** With `OPENAI_API_KEY` set, the command below sends the first three replay transcripts with automatic corrections and eligible suggestions to GPT-6 Luna. It ignores recorded votes and proposals. It uses the app's opt-in cleanup request and measures elapsed time and provider-reported tokens. Use only data you intend to share. Choose a limit from 1 to 50 rows. Each row must fit one cleanup segment. The report is `android/app/build/reports/vocabulary-luna.json`. Ordinary tests and replays make no provider calls.

```sh
./android/scripts/evaluate-vocabulary.sh --luna 3 /path/to/replay.json
```

### Compare local cleanup models

Use [the local runner](../android/scripts/evaluate-local.py) with compatible LiteRT-LM files on a supported CPU host. The runner uses `uv` to install the pinned LiteRT-LM Python API. Download model files separately. The two built-in Qwen3 revisions and checksums are in [Models.kt](../android/app/src/main/java/sh/shoaib/chupi/Models.kt). The [test fixture](../android/app/src/test/resources/local-cleanup.json) contains only synthetic examples, with a single optional match at most. No transcription or cleanup service is called.

```sh
uv run android/scripts/evaluate-local.py /path/to/Qwen3-0.6B.litertlm /path/to/Qwen3-1.7B.litertlm
```

The default `guarded` run evaluates local spelling decisions followed by Natural cleanup. Use `--strategy cleanup` to omit the spelling check. Two experimental alternatives are `choice` for sentence selection and `check` for a yes/no decision without grammar cleanup. Use `--strategy all` to run all four in sequence. The runner and the replay tests use the same Gradle output directory. Run them sequentially.

The runner uses four CPU threads, a 4,096-token context, a warmup request and greedy decoding. It caps short test responses at 64 tokens for cleanup, 12 for the local check and four for the experimental alternatives. The JVM applies Natural’s validation to each proposal. Look in `android/app/build/reports` for each model and strategy’s JSON scores and synthetic responses. Check term hits, control changes, rejected proposals and invalid choices together. The elapsed times cover the desktop conversation and inference. The scores include late responses so they can overstate what the phone delivers before its timeout.

To check the Android runtime on an isolated ARM64 device, run this optional test. It downloads the selected model in the test install, then logs nine synthetic results under `ChupiLocalModel` in Gradle’s per-test log. Pass `Qwen3-1.7B` to check the larger built-in model. The test waits for inference to finish and estimates what the 1.5-second spelling check and two-second grammar budget would keep for short dictations. Phone speed, warmup and memory pressure can change that outcome.

```sh
(cd android && ./gradlew :app:connectedDebugAndroidTest \
  '-Pandroid.testInstrumentationRunnerArguments.class=sh.shoaib.chupi.CleanupTest#localVocabulary' \
  -Pandroid.testInstrumentationRunnerArguments.vocabularyModel=Qwen3-0.6B)
```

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
