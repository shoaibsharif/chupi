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

Natural checks the result against your [personal dictionary](#personal-dictionary) decisions. It allows punctuation, capitalization, removal of repeated words and certain fillers. It rejects other wording and number changes. Other modes can change content more freely.

## Customize a mode

In **Modes**, select **New mode** or duplicate an existing mode. Give it a name and instructions such as “Turn this into a short shopping list. Keep every quantity and unit.” Choose **Default** to inherit a model or select a specific speech or cleanup model. Tap **Save and use**.

Use **Settings → Custom instructions** for preferences shared by every cleanup mode.

To try another style without recording again, open **History → Reprocess** and choose a mode. Chupi reuses the stored transcript. Changing the speech model at this point cannot recover audio.

## Personal dictionary

1. Open **Settings → Personal dictionary**, type the spelling you want and tap **Add word**. Words saved in 0.1.6 carry over automatically.
2. Tap **Test spelling** and paste a sample transcript. With **শোয়াইব** saved, try **আমার নাম সোয়াইপ** and **ডান দিকে সোয়াইপ করো**. The introduction gets the saved spelling. The swipe instruction stays intact. The preview shows automatic changes and possible matches separately. It runs on the phone without saving the sample. Tap **Check with** to try an installed local model.
3. If a mistake remains, tap the saved word. Under **Heard as**, add the exact word or phrase from the transcript, such as **শো আইব**. Check it again with **Test spelling**. Only add a form if you want it replaced every time.
4. To undo a correction, tap the word and remove that mishearing. The trash icon deletes a preferred word and all its mishearings.

TinyASR uses saved spellings as speech hints. During cleanup, Chupi applies exact spellings and taught phrases first. It can automatically fix capitalization and common Bangla sound confusions in longer words. It preserves endings such as **কে** and **ের**. For a word that also sounds like an action, the surrounding words matter. Teaching it under **Heard as** overrides that safeguard.

Choose **Models → Cleanup → Dictionary only** to apply your dictionary without grammar edits, translation or a model download. This also works if your selected local model is missing and you have no cloud fallback. Your choice of speech model stays the same.

**Natural** compares pronunciation across Bangla and English, including split words such as **git hub**. It skips close ties, apparent commands and many near-matches between different names. For up to three uncertain spellings per dictation, Chupi can ask a model to check the context. Chupi inserts only the saved spelling at the matched position.

- **Cloud cleanup** can review suggested spellings in the same request. For GPT-6 Luna or another cloud model, select it under **Models → Cleanup**, then enable **Settings → Personal dictionary → Use with cloud models**. This also enables [spelling hints for OpenAI speech](privacy.md#network-requests). No Qwen3 download is needed.
- **Local cleanup** uses the selected local writing model, including a compatible imported model. If a cloud fallback runs after local review, it cannot reverse those decisions.
- **Dictionary only** and **cloud cleanup with sharing off** can use an already installed Qwen3 model for review. Chupi prefers 0.6B, then 1.7B. It never downloads a model automatically.

Without a reviewer, automatic corrections and **Heard as** rules still work. Uncertain words stay unchanged if the answer is invalid or the local check exceeds 1.5 seconds. **Test spelling** runs on your phone and allows extra time for a local model to load. It never sends your sample to a provider.

**Exact matches only** turns off speech hints and pronunciation guesses. It retains capitalization, saved spellings and explicit **Heard as** replacements. When a mishearing could also be a valid word, teach a longer phrase. For example, save **আমার নাম সোয়াইপ** as a mishearing of **আমার নাম শোয়াইব** to keep other uses of **সোয়াইপ** intact. Check the original transcript before teaching a rule.

**Use with cloud models** is off by default. When it is off, cloud cleanup receives the original transcript. Chupi applies dictionary corrections on your phone. See [what gets sent](privacy.md#network-requests).

If cleanup fails, Chupi still applies the dictionary to the transcript. **Verbatim**, **No cleanup** and **Skip cleanup** return the speech transcript unchanged. **History → View transcript** shows the original when the result differs. **Reprocess** runs cleanup using your current dictionary.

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
