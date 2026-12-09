# Private project tracker

Nahhasio uses upstream **Beads `bd`**, pinned by `devenv.lock`. The `nahhasio-tasks`
command selects an embedded Dolt store in the ignored, owner-only `.beads-local/` directory.
The nested Git metadata belongs to the tracker, not the source checkout. The command does not
attach to the source repository's origin, add hooks, rewrite prompts, enable metrics or sync.

```sh
devenv shell -- nahhasio-tasks ready
devenv shell -- nahhasio-tasks show nah-filters
devenv shell -- nahhasio-tasks graph nah-retire
```

Open the current issue and its acceptance criteria, inspect the cited source, then verify the
smallest normal entry point. Use `search`, `create`, `update`, `dep add <dependent> <prerequisite>`,
`comment` and `close --reason` as needed. Keep pending choices as decision issues; closing one
requires the actual decision. Do not copy prompts, secrets, catalog records or account data into
issues. Stable engineering contracts and recovery commands still belong in source/docs.

## Initialize, back up and restore

Initialize a **new or disposable** tracker with `devenv shell -- nahhasio-tasks init`. A fresh
checkout does not contain existing issues. For continuity, recover from an approved private
backup rather than initializing a competing active tracker.

Run `devenv shell -- nahhasio-tasks backup` for a native Dolt backup at `.beads-local/backup/`.
Keep an independent copy on private storage; the in-checkout copy cannot survive checkout
or filesystem loss. Exported JSONL is interchange, not full recovery.

Restore into a **new** project copy/test directory. Initialize it, enter its `.beads-local`, then
use the pinned `bd` with metrics disabled and filesystem transport only:

```sh
env BD_DISABLE_METRICS=1 BD_DISABLE_EVENT_FLUSH=1 GIT_ALLOW_PROTOCOL=file \
  bd --sandbox backup restore /absolute/private/backup --force
```

Run the restore command from the initialized **destination's** `.beads-local` within the
development environment; `--force` replaces that destination's empty database. Check `ready`
and `show` for a known dependent issue before adopting the restore. Never run raw `bd init`
in the source checkout: upstream can discover a Git origin and stage or commit files there.

The 2026-12-09 disposable acceptance used separate processes to verify persistence, four
concurrent writes, dependency gating, and restoration into a new workspace. The initial local
backup is same-filesystem. No automatic remote backup or sync is configured.
