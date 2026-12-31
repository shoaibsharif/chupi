# Languages, writing modes and models

[Back to Chupi](../README.md) · [Installation](install.md) · [Privacy](privacy.md)

**Speech** turns audio into a transcript. **Cleanup** rewrites that transcript according to a **writing mode**. A mode can override either model. If you only want transcription, choose **Verbatim**.

## Choose a spoken language

Open **Models → Spoken language**. With the bundled TinyASR models, **Automatic** uses TinyLID to choose Bangla or English for each segment. Recognition uses one language per segment. A switch midway through a sentence can be missed.

For short messages, try **Bangla** or **English** explicitly. The spoken language controls recognition. The writing mode controls how the result reads.

## Add local cleanup

1. Open **Models** and download a writing model. The size shown is the file size. Inference also needs free memory.
2. Choose it under **Cleanup**. Keep **Speech** set to **TinyASR**.
3. Choose **Natural** and dictate a short sentence. Check **History** to see which models produced the result.

| Optional model | Approximate download | When to try it |
| --- | ---: | --- |
| [Qwen3 0.6B](https://huggingface.co/litert-community/Qwen3-0.6B) | 343 MB | Start here, especially on a phone with limited memory. |
| [Qwen3 1.7B](https://huggingface.co/litert-community/Qwen3-1.7B) | 977 MB | Compare the result on your phone if you have more space and memory. |

The app checks the size and SHA-256 digest of each built-in download. A failed or incomplete download leaves the transcript available. **Remove** deletes a downloaded copy from the app.

## Writing modes

Choose a mode on **Home**, in **Modes**, or by holding the [floating button](install.md#enable-the-floating-button). One selection applies across apps.

| Mode | Intended result |
| --- | --- |
| Natural | Keep the original language and wording. Tidy punctuation and capitalization. |
| Bangla | Write the message in Bengali script. |
| Banglish | Write Bangla phonetically in Latin letters and retain English words. |
| English | Translate the message into English. |
| Verbatim | Return the speech model’s transcript and skip cleanup. |

For example, “কাল দেখা হবে” could become “Kal dekha hobe” in Banglish or “See you tomorrow” in English. These examples illustrate the requested style. A writing model is required for transformations.

Natural checks the proposed text against the transcript. It can accept changes to punctuation and case, removal of a repeated word and removal of certain fillers. It rejects changes to other words or numeric tokens. This check cannot correct a misheard word in the original transcript. Other modes can change content more freely.

## Customize a mode

In **Modes**, select **New mode** or duplicate an existing mode. Give it a name and instructions such as “Turn this into a short shopping list. Keep every quantity and unit.” Choose **Default** to inherit a model or select a specific speech or cleanup model. Tap **Save and use**.

Use **Settings → Custom instructions** for preferences shared by every cleanup mode. Put names or special spellings in **Settings → Personal dictionary**, one per line. TinyASR uses the dictionary as a hint. It cannot guarantee a particular spelling.

To try another style without recording again, open **History → Reprocess** and choose a mode. Chupi reuses the stored transcript. Changing the speech model at this point cannot recover audio.

## Import a local model

Choose **Models → Import local model**, select a trusted file and choose the new entry under **Speech** or **Cleanup**.

- **Speech** accepts compatible TinyASR `.tzf` and `.tzf.gz` files. Automatic uses the first language in an imported pack. A manually selected language must exist in that pack.
- **Cleanup** accepts compatible `.litertlm` files. The current runtime uses a CPU backend with a 4,096-token context and expects a compatible conversation template.

A recognized file header does not guarantee that the model can run. If loading fails, return to the bundled models and remove the imported copy.

## Use a cloud provider

Read [what leaves your phone](privacy.md#network-requests) first. In **Models → Your API keys**, choose **Add key** next to the provider and save your own key. Select the provider under **Speech** or **Cleanup** to use it. The provider may bill your account.

| Provider | Speech model | Cleanup model |
| --- | --- | --- |
| OpenAI | `gpt-4o-mini-transcribe` | `gpt-4.1-mini` |
| Anthropic | — | `claude-haiku-4-5` |
| ElevenLabs | `scribe_v2` | — |

These are the model IDs requested by [the current app](../app/src/main/java/sh/shoaib/chupi/Cloud.kt). Availability depends on the provider and your account.

For local speech with optional cloud help, leave **Speech** on **TinyASR**, choose local cleanup, then select and confirm one **Cloud fallback** provider. To block provider calls, enable **Settings → Offline only** and select local models. Check custom mode overrides too.

## When cleanup takes too long

Chupi limits how long it waits for local cleanup **after transcription**. These limits do not include speech recognition or a subsequent network request.

| Recording length | Local cleanup budget |
| --- | --- |
| Under 15 seconds | 2 seconds |
| 15 to 59 seconds | 4 seconds |
| 1 to 5 minutes | 8 seconds |
| Over 5 minutes | 8 seconds plus 25 milliseconds for each additional second |

If local cleanup fails, times out, or changes wording that Natural protects, Chupi tries the selected fallback if allowed. Otherwise it uses the transcript. If the cloud request fails, you also get the transcript. Tap the lines during cleanup to stop waiting. **Verbatim** and **No cleanup** bypass fallback.
