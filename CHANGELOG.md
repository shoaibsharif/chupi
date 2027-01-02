# Changelog

## [0.1.7](https://github.com/shoaibsharif/chupi/releases/tag/v0.1.7)

- Add, delete and test words under **Settings → Personal dictionary**. Tap a saved word to teach Chupi how it gets misheard.
- **Natural** uses context to distinguish similar-sounding Bangla and English words. For example, it can correct a name in an introduction while keeping the word for “swipe” in an instruction.
- Choose **Models → Cleanup → Dictionary only** to apply saved spellings without rewriting or downloading a model. Turn on **Exact matches only** to skip pronunciation guesses and speech hints.
- Your chosen cleanup model can review uncertain spellings. With **Use with cloud models** enabled, cloud cleanup checks suggestions in the same request. This setting also shares spelling hints with OpenAI speech. It is off by default.

Install this APK over Chupi 0.1.3 or later to keep your settings, API keys and history. Your existing dictionary carries over. [Learn how to use the dictionary](https://github.com/shoaibsharif/chupi/blob/v0.1.7/docs/models.md#personal-dictionary).

## [0.1.6](https://github.com/shoaibsharif/chupi/releases/tag/v0.1.6)

- Personal dictionary spellings now work with any speech model when cleanup is on. Chupi applies them on your phone, including capitalization and common Bangla শ, ষ and স mix-ups.
- Natural mode now accepts a saved spelling when the cleanup model gets it right. History keeps the original transcript.
- Fixed the square icon and white rim in Android Accessibility settings. The centered waveform now follows the phone’s icon shape.
- Added a monochrome waveform for themed home screen icons.

Install this APK over Chupi 0.1.3 or later to keep your settings, API keys and history.

## [0.1.5](https://github.com/shoaibsharif/chupi/releases/tag/v0.1.5)

- Drag the floating waveform anywhere on the screen; it detaches into a floating circle and snaps smoothly to the left or right edge when released.
- Remember both the chosen side and vertical position across sessions, and mirror the recording and mode controls when docked on the left edge.
- Exclude the small floating tab from Android’s edge Back gesture so dragging inward from either edge works reliably.

## [0.1.4](https://github.com/shoaibsharif/chupi/releases/tag/v0.1.4)

- [Select a specific model](docs/models.md#use-a-cloud-provider) for speech, cleanup, custom modes and cloud fallback.
- See the chosen models on Home and the models used for each result in History.
- Keep existing keys and model selections when updating from 0.1.3.

## [0.1.3](https://github.com/shoaibsharif/chupi/releases/tag/v0.1.3)

- Changed the Android application ID and Kotlin namespace to `sh.shoaib.chupi`. Android installs this version separately from 0.1.1 and 0.1.2. [Follow the one-time setup](docs/install.md#update-an-existing-install).
- Renamed the Accessibility entry to **Chupi floating button** so both installations are easy to distinguish.
- Added the version and package ID to Settings. This build includes the floating button fix from 0.1.2.

## [0.1.2](https://github.com/shoaibsharif/chupi/releases/tag/v0.1.2)

- Fixed a crash that prevented the floating button from appearing after you enabled Chupi dictation.
- Added [setup instructions](docs/install.md#enable-the-floating-button) for restricted settings and the right-edge waveform.

Install this APK over 0.1.1 to keep your settings. If Home does not show **Ready in other apps**, switch **Chupi dictation** off and back on in Accessibility.

## [0.1.1](https://github.com/shoaibsharif/chupi/releases/tag/v0.1.1)

First public Android release for ARM64 phones running Android 13 or later.

- Dictate in Bangla or English with bundled TinyASR and TinyLID.
- Use the floating button with your current keyboard, or record and copy text from Home.
- Choose Natural, Bangla, Banglish, English, Verbatim or a custom writing mode.
- Add a local Qwen model, import compatible files or configure personal provider keys.
- Control encrypted history, optional text-only fallback and offline dictation.
- Switch between Light, Dark and System appearance.

The public build uses version code 3 and a dedicated release certificate. [Update instructions](docs/install.md#update-an-existing-install) cover earlier personal installations.
