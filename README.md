# Chupi

**Dictate in Bangla or English wherever you type on Android.** Tap the floating waveform, speak, then tap stop. Chupi puts the text at your cursor and leaves sending up to you.

[**Download the Android APK**](https://github.com/shoaibsharif/chupi/releases/latest/download/Chupi-arm64.apk) · [Release notes](https://github.com/shoaibsharif/chupi/releases/latest) · [Verify the download](docs/install.md#verify-the-download) · [Build from source](docs/build.md)

Android 13 or newer · ARM64 · English interface · Apache 2.0

![Chupi in a Bangla conversation. The right-edge button expands into a recording control or a writing mode picker.](docs/images/dictation.svg)

*Design preview of the floating controls. Your chat app and keyboard keep their own appearance.*

**Already have 0.1.1 or 0.1.2?** Chupi now uses the Android ID `sh.shoaib.chupi` and installs separately. [Read how to switch](docs/install.md#update-an-existing-install) before removing the older app.

## Try it in a minute

1. [Install the APK](docs/install.md). Open Chupi, allow the microphone and choose **Try dictation**. You can skip the model download.
2. On **Home**, tap the large waveform and say “কাল বিকেলে দেখা হবে” or “See you tomorrow afternoon.” Tap the square to stop. Your transcript appears with a **Copy** button.
3. To dictate directly into another app, tap **Floating button** and enable **Chupi floating button** in Android Accessibility. Open a draft message and tap the waveform at the edge, or drag it to move to either side.

> [!IMPORTANT]
> Chupi uses the field that has focus **when processing finishes**. If you switch apps while it works, the text can land in the new app. Check the destination before sharing anything sensitive.

## What runs on your phone

The APK includes [TinyASR](https://github.com/dkaraush/tinyasr) and automatic language detection. Basic dictation works offline without an account, subscription or API key. Add a local Qwen model for punctuation, cleaner phrasing or translation.

| If you want to… | Start here |
| --- | --- |
| Keep your words and tidy punctuation | Use **Natural** with a [local cleanup model](docs/models.md#add-local-cleanup). |
| Write Bangla in Latin letters | Choose **Banglish** in [writing modes](docs/models.md#writing-modes). |
| Keep the recognizer’s exact output | Select **Verbatim**. |
| Help Chupi spell a name | Add it under [**Settings → Personal dictionary**](docs/models.md#personal-dictionary) and try **Test spelling**. |
| Apply spelling corrections without rewriting | Choose **Models → Cleanup → Dictionary only**. No model download is required. |
| Use your own local model | [Import a compatible file](docs/models.md#import-a-local-model). |
| Choose a cloud model | [Add a key](docs/models.md#use-a-cloud-provider), then pick models separately under **Models → Speech** and **Models → Cleanup**. |
| Control what leaves your phone | Read the [privacy guide](docs/privacy.md). |

Chupi keeps encrypted history for seven days by default. Cloud speech, cloud cleanup and automatic cloud fallback are separate choices. Read [what each provider receives](docs/privacy.md#network-requests) before enabling one.

## Documentation

- [Install, update and troubleshoot](docs/install.md)
- [Languages, writing modes and models](docs/models.md)
- [Permissions, data storage and privacy](docs/privacy.md)
- [Build, test and sign an APK](docs/build.md)
- [How dictation works](docs/architecture.md)
- [Contribute](CONTRIBUTING.md) · [Report a security issue privately](SECURITY.md) · [Changelog](CHANGELOG.md)

## Project status

Chupi is an early Android release. Short clips, language switches within a sentence and unusual names can produce mistakes. Some editors ignore text insertion. Review important messages before sending. [Known limitations and fixes](docs/install.md#troubleshooting) cover these cases.

## License and credits

Chupi is available under the [Apache License 2.0](LICENSE). It uses [TinyASR and TinyLID](https://github.com/dkaraush/tinyasr), [Telegram’s speech models](https://huggingface.co/TelegramMessenger/TinyASR), [Silero VAD](https://github.com/snakers4/silero-vad) and [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM). See [third-party notices](android/app/src/main/assets/notices.txt) and the [optional model cards](docs/models.md#add-local-cleanup).
