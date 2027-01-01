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

Natural checks the proposed text against the transcript after applying your [personal dictionary](#personal-dictionary) to both. It can accept changes to punctuation and case, removal of a repeated word and removal of certain fillers. It rejects changes to other words or numeric tokens. Other modes can change content more freely.

## Customize a mode

In **Modes**, select **New mode** or duplicate an existing mode. Give it a name and instructions such as “Turn this into a short shopping list. Keep every quantity and unit.” Choose **Default** to inherit a model or select a specific speech or cleanup model. Tap **Save and use**.

Use **Settings → Custom instructions** for preferences shared by every cleanup mode.

To try another style without recording again, open **History → Reprocess** and choose a mode. Chupi reuses the stored transcript. Changing the speech model at this point cannot recover audio.

## Personal dictionary

In **Settings → Personal dictionary**, enter one preferred spelling per line. TinyASR uses these entries as recognition hints. With cleanup enabled, Chupi also applies spellings on your phone after any speech model, including Whisper 1. For example, saving **শোয়াইব** changes **সোয়াইব** to **শোয়াইব** even if the cleanup model repeats the original spelling.

Chupi matches whole, single-word entries. It restores capitalization and treats শ, ষ and স as possible alternatives in words with at least three Bangla letters. The rest of the word must match. If several saved spellings match, Chupi leaves the word alone.

The spelling check still runs if cleanup fails. **Verbatim**, **No cleanup** and **Skip cleanup** return the speech transcript unchanged. You can review the original in **History → View transcript** when the result differs.

## Import a local model

Choose **Models → Import local model**, select a trusted file and choose the new entry under **Speech** or **Cleanup**.

- **Speech** accepts compatible TinyASR `.tzf` and `.tzf.gz` files. Automatic uses the first language in an imported pack. A manually selected language must exist in that pack.
- **Cleanup** accepts compatible `.litertlm` files. The current runtime uses a CPU backend with a 4,096-token context and expects a compatible conversation template.

A recognized file header does not guarantee that the model can run. If loading fails, return to the bundled models and remove the imported copy.

## Use a cloud provider

Read [what leaves your phone](privacy.md#network-requests) first. The provider may bill your account.

1. In **Models → Your API keys**, tap **Add key** for a provider and save your key. If the button says **Replace**, the key is already saved.
2. Return to the top of **Models**. Tap **Speech** and choose a transcription model under OpenAI or ElevenLabs. Confirm before sending audio. Keep **TinyASR** to transcribe locally.
3. Tap **Cleanup** and choose a writing model under OpenAI or Anthropic. To keep the raw transcript, choose **No cleanup**.
4. Check **Home** for the active pair. A custom mode can override either choice. **Verbatim** always skips cleanup.

For example, choose **ElevenLabs · Scribe v3** for speech and **OpenAI · GPT-5.4 mini** for cleanup. ElevenLabs receives the audio and OpenAI receives the transcript and instructions. You can use OpenAI for both steps with a single key.

| Provider | Speech | Cleanup |
| --- | --- | --- |
| OpenAI | [GPT Transcribe, GPT-4o mini Transcribe, GPT-4o Transcribe, Whisper 1](https://developers.openai.com/api/docs/guides/speech-to-text) | [GPT-6 Luna](https://developers.openai.com/api/docs/models/gpt-6-luna), [GPT-5.4 mini](https://developers.openai.com/api/docs/models/gpt-5.4-mini), [GPT-6.1 Terra](https://developers.openai.com/api/docs/models/gpt-6.1-terra), GPT-4.1 mini, GPT-4o mini, GPT-4.1 |
| ElevenLabs | [Scribe v3, Scribe v2, Scribe v1](https://elevenlabs.io/docs/overview/models) | — |
| Anthropic | — | [Claude Haiku 5.5, Sonnet 5.6, Opus 5.6, Haiku 4.5, Sonnet 4.6](https://platform.claude.com/docs/en/models/overview) |

Chupi uses a [built-in list of model IDs](../android/app/src/main/java/sh/shoaib/chupi/CloudModels.kt). Opening a picker or saving a key makes no provider requests. A listed model may be unavailable to your account. **Legacy** marks older models that providers may retire. Check [OpenAI’s retirement schedule](https://developers.openai.com/api/docs/deprecations) if an older model stops working.

**Upgrading from 0.1.3** keeps your saved keys and previous models. OpenAI used GPT-4o mini Transcribe for speech and GPT-4.1 mini for cleanup. ElevenLabs used Scribe v2 and Anthropic used Haiku 4.5. You can change each independently.

For optional backup, choose a local cleanup model, then select and confirm a specific **Cloud fallback** model. Fallback only applies to local cleanup. Removing a key resets its selections, including custom mode overrides. **Settings → Offline only** hides cloud choices and blocks provider requests.

## When cleanup takes too long

Chupi limits how long it waits for local cleanup **after transcription**. These limits do not include speech recognition or a subsequent network request.

| Recording length | Local cleanup budget |
| --- | --- |
| Under 15 seconds | 2 seconds |
| 15 to 59 seconds | 4 seconds |
| 1 to 5 minutes | 8 seconds |
| Over 5 minutes | 8 seconds plus 25 milliseconds for each additional second |

If local cleanup fails, times out, or changes wording that Natural protects, Chupi tries the selected fallback if allowed. Otherwise it uses the transcript. If the cloud request fails, you also get the transcript. Tap the lines during cleanup to stop waiting. **Verbatim** and **No cleanup** bypass fallback.
