# Catalog editing over HTTPS

[Development operator guide](../development/getting-started.md#direct-database-operator-cli) ·
[Family-server handoff](family-server.md) · [Release policy](../project/roadmap.md)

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

## Proposed scoped MCP for AI

Keep the local Rust CLI for recovery, migrations and deterministic scripts. Give agents a small
MCP interface over the same authenticated Rust catalog operations used by Compose, without
giving the MCP process the database owner's credentials. A second remote CLI is optional if
human automation needs it; it would call the same operations.

1. **Read-only pilot on Shadow.** Start with local `stdio`, an explicit server selection with
   verified identity, and a separately revocable read grant. Expose bounded work search,
   selected work details, and release or missing-data queues. Return structured results with IDs
   and clear errors. Use the [official Rust MCP SDK](https://github.com/modelcontextprotocol/rust-sdk)
   after confirming interoperability with the chosen AI client.
2. **Review proposals.** Let AI prepare an Add Work draft or suggest metadata, artwork or schedule
   changes with source evidence. Reuse the existing editor review and show a human the exact diff.
   Treat provider text as data. Keep catalog reads bounded and return only fields needed by the tool.
3. **Support explicitly approved apply.** Reuse the server's revision checks and audit trail.
   Check actor, grant, target and the reviewed payload at apply time. A new revision or expired
   review requires fresh approval. Use a grant that can expire or be revoked independently of the
   operator account. Keep arbitrary SQL, host commands, credentials, and maintenance outside
   the MCP tools.

Verify against a disposable server: allowed and denied records, expired/revoked grants, read-only
scope, stale review and retry after an uncertain save. Add
[Streamable HTTP](https://modelcontextprotocol.io/specification/latest/basic/transports) only if
another machine needs MCP directly. Keep PostgreSQL private and avoid adding another write path.

See the [database ownership guide](../catalog/database.md) for snapshot refresh and
[verification procedures](../development/testing.md) for isolated server testing.
