# Security policy

## Report a vulnerability privately

[Open a private vulnerability report](https://github.com/shoaibsharif/chupi/security/advisories/new) for problems involving unauthorized recording, unexpected data sharing, key exposure, unsafe model handling or insertion into protected fields.

Include the affected Chupi version, Android version, the smallest reproducible example and the impact. Use fake content and redact personal information. Do not attach real keys, voice recordings, private transcripts, keystores or unfiltered device logs. Keep sensitive details out of public issues and pull requests.

If you suspect a provider key has leaked, revoke it through the provider. Removing the local copy alone cannot invalidate it.

## Scope

Start with the [latest release](https://github.com/shoaibsharif/chupi/releases/latest). Mention older versions if you have already tested them. The [privacy guide](docs/privacy.md) explains expected data flows and retention. The [installation guide](docs/install.md#verify-the-download) lists the signing fingerprint and verification steps.

Never share your Android signing material with a contributor. The public build workflow requires no signing secrets or provider credentials.
