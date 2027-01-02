# Privacy and permissions

[Back to Chupi](../README.md) · [Models](models.md) · [Report a security issue](../SECURITY.md)

Chupi runs speech recognition on the phone by default. It has no Chupi account, backend or analytics service. You choose whether to use a third-party provider.

## Keep dictation offline

1. Open **Settings → Offline only** and turn it on.
2. In **Models**, choose **TinyASR** for speech. Choose a downloaded local model or **No cleanup** for text.
3. If you use custom modes, check their model overrides. A cloud speech selection cannot run offline.
4. Turn on airplane mode and try a short dictation on **Home**.

**Offline only** blocks speech and cleanup provider requests. You can still start a model download. Changing a setting cannot recall data already sent.

## Accessibility

The floating button requires Android Accessibility access. Chupi uses the input method connection to receive editor information and commit text at the current cursor. The [service declaration](../android/app/src/main/res/xml/dictation.xml) disables retrieval of window content. Chupi does not need to replace your keyboard.

Chupi skips locked screens, its own editors and Android input types marked as passwords. It relies on the host app to label a field correctly. Avoid dictating passwords, recovery codes and other secrets.

When processing ends, Chupi checks the current editor. Switching to a different field can change where your text lands. If no eligible cursor exists, the overlay offers **Copy text** for up to 30 seconds while unlocked. The destination app controls the text once it receives it.

You can turn off **Chupi floating button** in Android Accessibility at any time. Standalone recording on **Home** still works with microphone access.

## Microphone and history

- **Microphone** captures audio for a recording you start. An Android foreground service runs during capture. The app processes audio in memory and does not save recordings to history.
- **History** can hold the transcript, final text, mode, language, duration and model choices. **Settings → Keep history** offers Off, 1 day, 7 days (default) or 30 days. Chupi checks expiration on startup, when retention changes and every ten minutes while the process is running.
- **Delete** removes one entry. **Clear all** deletes saved entries. Turning history off also clears existing entries. An active result may remain on Home until you start another session or the process closes.
- **Copy** puts the text on Android’s clipboard. Chupi marks it sensitive. Copies and text already inserted into other apps are outside Chupi’s history controls.

## Network requests

| Choice | What Chupi sends | Destination |
| --- | --- | --- |
| Bundled or imported local speech and local cleanup | No dictation data over the network | Your phone |
| Download a listed writing model | A request for the chosen model file | Hugging Face and its file hosts |
| Cloud speech | Audio segments, model ID, selected language when specified and optional OpenAI spelling hints | OpenAI or ElevenLabs |
| Cloud cleanup or enabled fallback | Transcript, cleanup instructions, selected model ID and optional dictionary suggestions | OpenAI or Anthropic |

Requests to a provider include your API key for that provider. The receiving service can also see connection metadata. Its own terms, retention rules and fees apply.

**Settings → Personal dictionary → Use with cloud models** is off by default. With it off, Chupi sends no dictionary list and uses the original transcript for cloud cleanup. Names recognized in the audio can still appear in that transcript.

With sharing enabled, OpenAI speech receives a short list of preferred spellings with each audio segment, even if you never say those words. Chupi selects complete entries in list order up to 200 UTF-8 bytes, skipping entries that do not fit or contain angle brackets. ElevenLabs speech receives no list.

Cloud cleanup and fallback can then receive text with automatic corrections. **Natural** can include up to three pending matches per dictation in the cleanup requests. Each includes the heard words, their position and a suggested spelling. The provider can approve or reject each match. A fallback receives no pending matches after a local review. Other writing modes can include up to six suggestions per segment with the kind of match. Suggestions can include saved words you did not say. **Exact matches only** disables speech hints and suggestions while still allowing corrected text to go to cloud cleanup when sharing is enabled.

**Dictionary only** never calls cloud cleanup. It leaves your chosen speech provider in place. Chupi never sends the separate list of mishearings. **Test spelling** works locally and does not save its input.

Long recordings can send audio segments before you press Stop. Cancel discards the current session locally. It cannot undo requests already made. With local speech and cloud cleanup, audio stays on the phone. Reprocessing history can also send text if your new mode uses a cloud model.

A history entry records the models that produced the result. It is **not a network log**. A failed or rejected cloud attempt can still have reached a provider.

## Local storage and API keys

The [storage implementation](../android/app/src/main/java/sh/shoaib/chupi/Storage.kt) encrypts settings, API keys and history payloads with AES-GCM using an [Android Keystore key](https://developer.android.com/privacy-and-security/keystore). The Room database keeps row IDs and timestamps in the clear. Model files live in app storage. The app [excludes private data from Android backup and transfer](../android/app/src/main/res/xml/privacy.xml).

Chupi must decrypt a provider key to use it. A compromised phone or modified build can expose it. Use a separate key with limited privileges and spending where available. Remove it under **Models** to stop using it in Chupi. Revoke a leaked key with the provider.

Never paste real keys, private messages or unredacted logs into a GitHub issue.
