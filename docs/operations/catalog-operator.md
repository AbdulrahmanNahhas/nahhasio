# Catalog editing over HTTPS

[Development operator guide](../development/getting-started.md#direct-database-operator-cli) ·
[Family-server handoff](family-server.md) · [Delivery phases](../project/0.2x-plan.md)

## Use the available path

For an authorized family-catalog operation, start with the existing
[HTTPS read/export workflow](family-server.md#authenticated-catalog-inspection) and
[transactional editor](family-server.md#supported-https-writes). They cover routine work
reads, create, review and save, as well as supported artwork and reference operations. Use the
current server identity and HTTPS trust setup with an authorized application session.
Resolve exact IDs, export the original, review the intended projection, apply the authorized
change, and re-export. Refresh private derived lists after authorized family changes.
Use SSH for an explicitly authorized host/database operation that needs it. The installed
direct PostgreSQL operator and the independent Shadow development copy have different targets.

## 0.2.2 scoped operator CLI

Deliver the first supported remote workflow on Shadow using the existing Rust editor service
and document contract. Choose the target explicitly, show the server name and verified UUID,
and expose structured output suitable for agents and humans. Start with capability discovery,
bounded catalog search, work export, review/dry run, apply an explicit reviewed change, and
re-export verification. Artwork and common references can follow through the same typed service.
Use a named connection and a documented credential source so a new task can reuse the correct
target without interactive SSH or re-entering connection details.

- Start with the supported application session flow if needed to deliver the client before
  scoped keys. Establish a service-owned, separately revocable credential for regular
  automation. Issue it through an authorized owner/admin flow with a named purpose, expiry,
  and bounded capability such as catalog read or reviewed catalog write. Use protected local
  credential storage or a separately managed secret source. Keep keys out of command arguments,
  default output, Git, and shared logs.
- Enforce the grant on the server and recheck it at save, including actor/session/credential
  identity, current scope, server target and record revision. Bind review evidence to the exact
  proposal. Use the existing transaction and audit model. Report conflicts or server restart
  as needing a fresh review. Make ambiguous retry outcomes verifiable by re-reading the target.
- Share JSON schema and result handling with the normal editor. Prefer an ordinary CLI over a
  separate gateway. Consider an agent tool adapter only once several real workflows establish
  a need. Support results with IDs, revisions, safe error categories, and a readable diff.
  Treat database migrations, arbitrary SQL, host commands, maintenance, credential reads and
  destructive operations as separate scopes. Keep PostgreSQL and host administration private.
- Verify on a disposable restored server with a real HTTPS client. Exercise explicit target
  selection, expired/revoked tokens, read-only scope, private or unauthorized records,
  stale reviews, duplicate requests, and post-save verification. Measure how many commands
  and interactions a routine edit takes from a fresh agent session. Test application releases
  and older server capability responses before making the new path the default.

See the [database ownership guide](../catalog/database.md) for snapshot refresh and
[verification procedures](../development/testing.md) for isolated server testing.
