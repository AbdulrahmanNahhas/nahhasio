# Design references

[Documentation index](../README.md) · [Design rules](design-rules.md)

## UI and UX inspiration

- [Muvy (Arabic)](https://muvyapp.com/ar) — Media tracker. Reference for Arabic-first browsing, visual hierarchy, and tracking flows.
- [Movie Paradise](https://movieparadise.app/) — Media tracker. Reference for catalog presentation, discovery, and personal library flows.

- [Nuvio](https://nuvio.tv/) — Reference for adjustable navigation, artwork-led details, and
  collections. See [tooling research](../project/media-tooling-research.md#nuvio-and-stremio-ideas-to-adapt)
  for source badges, setup and shelf-building ideas and the
  [desktop stack comparison](../project/media-tooling-research.md#nuvio-desktop-and-nahhasio-technology).

## Design ideas

### Sign-in and device profiles

Use Nuvio's “Who's watching?” screen as a reference for keeping the heading, avatar choices and
add-account action close together. Keep Nahhasio's Arabic RTL, wordmark, colors and artwork.
Show the add-account action in the same part of the layout when no accounts are saved. Keep
library status and recovery available below the account choice; a connection error should be
easy to find without pushing the primary action below the first viewport. Compare the same
states in both clients: saved accounts, no accounts, and an unavailable library. The Nahhasio
feedback image shows the latter two together. Preserve
[local account and device-library behavior](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md#linux-settings-sign-in-and-artwork) in
the Compose port.

The Compose email-only preview uses the same visual order: wordmark, account action, then the
selected library. Open the credential form on demand rather than making it the first screen.
When remembered accounts are ported, place those profiles alongside the email action; do not
add a second profile system.

## Other resources

Collect supporting links for accessibility, Arabic typography, interaction patterns, and implementation.
