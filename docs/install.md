# Install Chupi

[Back to Chupi](../README.md) · [Models](models.md) · [Privacy](privacy.md)

Chupi supports **ARM64 Android phones running Android 13 or newer**. The APK is about 100 MB. Leave extra space for the bundled speech models and any writing models you download.

If you already use 0.1.1 or 0.1.2, [read how to switch](#update-an-existing-install) first.

## Download and install

1. Open [GitHub Releases](https://github.com/shoaibsharif/chupi/releases/latest) on your phone. Under **Assets**, choose [Chupi-arm64.apk](https://github.com/shoaibsharif/chupi/releases/latest/download/Chupi-arm64.apk). GitHub’s source archives contain code.
2. [Verify the download](#verify-the-download) if you have a computer available. Open the APK on your phone. If Android asks, permit installation from the app you used to open it. You can turn that permission off afterward.
3. Open Chupi and grant microphone access. Tap **Try dictation**. The writing model is optional.
4. Tap the waveform on **Home**, speak, then stop. Use **Copy** to paste the result anywhere.

## Enable the floating button

1. In Chupi, tap **Floating button**. Read the disclosure, then tap **Open settings**.
2. Find **Chupi floating button** in Android Accessibility. On some phones it appears under **Downloaded apps** or **Installed apps**. Turn on the service. The separate shortcut is optional.
3. Return to Chupi. On **Home**, check that **Floating button** says **Ready in other apps**.
4. In another app, tap a message draft or a search field, such as **Search contacts**. Look for a small black tab with a white waveform on the edge. Tap the tab to open the recording bar, or drag it to move to either side. Your usual keyboard stays active.

If you see **App was denied access**, review [Android’s restricted settings guidance](https://support.google.com/android/answer/12623953?hl=en) and [how Chupi uses the permission](privacy.md#accessibility). Only for a build you trust, open **Settings → Apps → Chupi → ⋮ → Allow restricted settings** and confirm. Return to Accessibility to turn on **Chupi floating button**. You can keep using **Home** without Accessibility.

| Gesture | Result |
| --- | --- |
| Tap the docked waveform | Start recording. |
| Drag the waveform anywhere | Detach it into a floating circle and release to snap to the left or right edge. |
| Hold the waveform | Browse writing modes with the arrows. Tap the check mark to confirm. |
| Tap the red square | Stop recording and process your speech. |
| Tap × | Discard the recording. Cloud segments may already have been sent. |
| Tap the lines during cleanup | Skip cleanup and use the transcript. |
| Tap **Copy text** | Copy the result when Chupi cannot find an eligible cursor. |

Chupi never presses Send. It targets the **current** cursor at completion, even after an app switch. Keep the intended field focused. Disable **Chupi floating button** in Android Accessibility to remove the overlay.

## Update an existing install

**From 0.1.3 onward**, install the next signed APK over the existing app. Check the bottom of Chupi’s **Settings** for the version and package ID, `sh.shoaib.chupi`. If Android rejects an update, check the version and signing certificate before considering a reinstall.

**Moving from 0.1.1 or 0.1.2** requires a one-time setup. Android treats the [new application ID](https://developer.android.com/build/configure-app-module#set-application-id) as a separate app. The old copy (`dev.boli.android`) can stay installed while you switch.

1. In Android Accessibility, turn off the old **Chupi dictation** service so only one waveform appears.
2. Install the latest APK and tap **Open** when installation finishes. Allow the microphone, then enable **Chupi floating button** in Accessibility.
3. Set your preferences again. History, API keys and downloaded models stay in the old app. Re-enter any keys and download or import optional models in the new app.
4. Test the new button and save any text you need from the old app before removing it. Uninstalling the old copy erases its data.

If you need the floating button fix while keeping the original installation and its data, [0.1.2](https://github.com/shoaibsharif/chupi/releases/tag/v0.1.2) can update 0.1.1 in place.

## Verify the download

Download the APK and [its SHA-256 file](https://github.com/shoaibsharif/chupi/releases/latest/download/Chupi-arm64.apk.sha256) from the **same release**. In the directory containing both files, run the appropriate command.

**macOS**

```sh
shasum -a 256 -c Chupi-arm64.apk.sha256
```

**Linux**

```sh
sha256sum -c Chupi-arm64.apk.sha256
```

**Windows PowerShell**

```powershell
Get-FileHash .\Chupi-arm64.apk -Algorithm SHA256
Get-Content .\Chupi-arm64.apk.sha256
```

On Windows, compare the two hashes ignoring letter case. A mismatch means you should discard the file and download it again.

For an additional check, use [Android’s apksigner](https://developer.android.com/tools/apksigner) from the SDK Build Tools.

```sh
apksigner verify --verbose --print-certs Chupi-arm64.apk
```

The current release certificate’s SHA-256 fingerprint is `fe061f0418351348074cfc3c2d8cd78acfbbcdbd674f64140df7823f900e19e2`. This identifies the signing certificate. The APK checksum changes with each build.

## Troubleshooting

| Symptom | What to try |
| --- | --- |
| No floating button | Version 0.1.1 crashes when the service starts. [Choose an update](#update-an-existing-install). If **Ready in other apps** is missing on Home, switch **Chupi floating button** off and back on in Accessibility. Try a normal text field outside Chupi. Password fields are excluded. |
| The button says **Inserted** but the field is empty | Some editors reject the Android text command silently. Recover the result from **History** if saving is enabled, or dictate on **Home** and copy. |
| The microphone stays silent | Allow microphone access in Android settings and check the phone’s microphone privacy toggle. Test on **Home** first. |
| A short phrase uses the wrong language | Choose **Models → Spoken language → Bangla** or **English**. Try a longer sentence. |
| Text is unchanged | Check **Models → Cleanup**, the active mode and the model download. [Cleanup can fall back to the transcript](models.md#when-cleanup-takes-too-long). |
| A cloud model is missing | Check **Models → Your API keys** and **Settings → Offline only**, then open **Speech** or **Cleanup** at the top of Models. [See supported models](models.md#use-a-cloud-provider). |
| Cloud speech is unavailable | Check the selected model, key and **Offline only**. To stay offline, choose **TinyASR** for speech, including in mode overrides. |
| A model will not install | Check the file type, free space and connection. Try the smaller [local model](models.md#add-local-cleanup). |

If the problem persists, [report a bug](https://github.com/shoaibsharif/chupi/issues/new/choose) using a made-up sentence. Keep private text, recordings and keys out of public reports.
