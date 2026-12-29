# Client architecture

[Compose client](../../apps/watch/compose/README.md) · [Component map](compose-ui.md) ·
[Player](player-production.md) · [Product ownership](../project/overview.md#product-ownership)

Compose owns navigation, account-scoped device data, contextual editing and playback presentation.
Linux uses libmpv via its native adapter. The Rust API owns access checks, server-side media,
provider secrets and torrent leases. PostgreSQL owns catalog and account identity. The desktop
connection importer can copy verified server enrollments from the released GTK client without
changing the previous profile.

The [released GTK architecture](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/architecture.md) remains available for
compatibility and recovery.
