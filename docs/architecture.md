# How dictation works

[Back to Chupi](../README.md) · [Build and test](build.md) · [Privacy](privacy.md)

Chupi is a single Android application. The Compose screen and floating controls share one recording session. The speech model produces text, an optional writing model processes it, and the session returns the result to the caller.

```mermaid
flowchart TD
    H[Home] --> S[Start session]
    D[Floating button] --> S
    S --> M[Microphone and segmentation]
    M -->|Local speech| L[TinyLID and TinyASR]
    M -->|Cloud speech selected| P[Speech provider]
    L --> T[Transcript]
    P --> T
    T -->|Verbatim or no cleanup| R[Result]
    T -->|Dictionary only| V[Local spelling corrections]
    V --> R
    T -->|Local cleanup| Q[LiteRT-LM]
    T -->|Cloud cleanup selected| C[Text provider]
    Q -->|Accepted| R
    Q -->|Failure and fallback enabled| C
    Q -->|Failure without fallback| R
    C -->|Accepted or use transcript| R
    R --> A[Home result or current editor]
    R -->|History enabled| B[Encrypted history entry]
```

## Capture and language selection

[Capture.kt](../android/app/src/main/java/sh/shoaib/chupi/Capture.kt) starts a microphone foreground service. The overlay uses a short-lived activity to make the request. [Session.kt](../android/app/src/main/java/sh/shoaib/chupi/Session.kt) reads 16 kHz mono PCM, separates segments at pauses after 12 seconds, and caps each segment at 30 seconds. Transcription can start while recording continues.

[Models.kt](../android/app/src/main/java/sh/shoaib/chupi/Models.kt) prepares model files. The [JNI bridge](../android/app/src/main/cpp/native.cpp) serializes native recognition. Automatic mode compares Bangla and English. When detection is uncertain, it falls back to the last recognized language, initially Bangla. TinyASR takes one language per segment. Imported speech models follow the [import rules](models.md#import-a-local-model).

## Processing and fallback

[Core.kt](../android/app/src/main/java/sh/shoaib/chupi/Core.kt) resolves the active mode, model overrides and prompt. [Session.kt](../android/app/src/main/java/sh/shoaib/chupi/Session.kt) warms a local writing model during recording and applies the [cleanup budget](models.md#when-cleanup-takes-too-long) once the transcript is ready. The Natural mode check compares normalized word order and numeric tokens. It can detect dropped words but cannot verify the meaning of punctuation or the accuracy of speech recognition.

[Dictionary.kt](../android/app/src/main/java/sh/shoaib/chupi/Dictionary.kt) prepares TinyASR hints and matches saved spellings and user-taught phrases. It resolves exact words and taught phrases, then looks for possible matches over one to three words. [Phonetics.kt](../android/app/src/main/java/sh/shoaib/chupi/Phonetics.kt) maps Bangla and Latin spellings into a common alphabet and ranks candidates by weighted edit distance. These scores order spellings and do not estimate probabilities. Common Bangla suffixes stay attached. Close ties and short ambiguous words get no suggestion.

[SpellingReview.kt](../android/app/src/main/java/sh/shoaib/chupi/SpellingReview.kt) selects up to three uncertain matches in Natural. An installed local cleanup model reviews them in one request with limited context. Dictionary only and cloud cleanup without sharing can reuse an installed Qwen3. No reviewer is required for automatic matches. Exact-only mode bypasses both speech hints and approximate matching.

[CloudSpelling.kt](../android/app/src/main/java/sh/shoaib/chupi/CloudSpelling.kt) adds pending matches to the selected cloud cleanup request when sharing is enabled. It maps each match to its segment after automatic edits. The provider returns punctuation and a boolean per candidate in order. Strict JSON parsing rejects missing, duplicate, extra or mistyped fields. Votes are scoped to the original word positions and validated together after all segments return. A failed response commits no cloud edits. A completed local review, including a rejection or timeout, prevents a second review by cloud fallback.

[Core.kt](../android/app/src/main/java/sh/shoaib/chupi/Core.kt) retains raw speech for history. Cloud cleanup without dictionary sharing receives the original transcript. Chupi applies approved matches on the device before checking the final words, order and numeric expressions. Invalid rewrites fall back to the locally corrected transcript. Skip and raw modes preserve speech output. Other writing modes may use up to six ranked suggestions per chunk when sharing is allowed.

[Cloud.kt](../android/app/src/main/java/sh/shoaib/chupi/Cloud.kt) builds provider requests and rechecks [dictionary sharing](privacy.md#network-requests) for each segment. Cloud speech and cloud text are independent decisions. A local cleanup failure can route text to a configured fallback. It never changes the speech provider.

## Delivery

[DockService.kt](../android/app/src/main/java/sh/shoaib/chupi/DockService.kt) uses Android’s accessibility input method and a non-focusable overlay. [FloatingBar.kt](../android/app/src/main/java/sh/shoaib/chupi/FloatingBar.kt) draws the controls and handles taps, holds and drags.

For overlay sessions, the service checks the current editor at completion and calls `commitText`. It does not issue a send action. Android provides no acknowledgment that the destination displayed the text. If no eligible editor is available, Chupi can offer Copy. Standalone sessions display the result on Home.

## Code map

| Area | Source |
| --- | --- |
| Onboarding, appearance and Home | [MainActivity.kt](../android/app/src/main/java/sh/shoaib/chupi/MainActivity.kt) |
| Permissions, model choices and API keys | [Preferences.kt](../android/app/src/main/java/sh/shoaib/chupi/Preferences.kt) |
| Mode editor, history and reprocessing | [Writing.kt](../android/app/src/main/java/sh/shoaib/chupi/Writing.kt) |
| Encrypted settings and Room history | [Storage.kt](../android/app/src/main/java/sh/shoaib/chupi/Storage.kt) |
| JVM and Android tests | [Unit tests](../android/app/src/test/java/sh/shoaib/chupi) and [device tests](../android/app/src/androidTest/java/sh/shoaib/chupi) |
| Light and dark design studies | [Self-contained HTML boards](../taste/chupi/boards.html), opened locally in a browser |

The [Android application ID and Kotlin namespace](../android/app/build.gradle.kts) are `sh.shoaib.chupi`. The JNI entry point in `libchupi.so` and the [R8 keep rule](../android/app/proguard-rules.pro) refer to `sh.shoaib.chupi.NativeSpeech`. The [installation guide](install.md#update-an-existing-install) explains the one-time change in version 0.1.3.
