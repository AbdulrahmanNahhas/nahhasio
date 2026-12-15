# Family account access and remote browsing

[Release policy](roadmap.md) · [Project scope](overview.md) ·
[Authorization ownership](../catalog/service-ownership.md) · [Current account behavior](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/docs/desktop/behavior.md#linux-settings-sign-in-and-artwork)

Give the operator an easy way to answer two questions. What can this account see, and what can it
do at home or away? Keep the family catalog, preferences, tracking, and grants on the home server.
Reuse the same decisions for Linux, Android, and any future authenticated viewer.

Start essential server enforcement in 0.2.1. Verify enforced audience and direct media access
before onboarding new clients or enabling external titles and remote access. The later
account workspace can add additional policy controls after the server boundary is in place.

## What is present in 0.2.0 source

- The [viewer guard](../../apps/server/src/auth/mod.rs) currently accepts unrestricted viewers,
  protects private work reads and denies restricted policies until filtering exists. The artwork
  handler checks asset visibility before reading bytes or returning a 304. A member can see an
  asset shared with a visible work, but not a private-only or unassigned asset. HTTP caches
  must revalidate before reuse; device or offline storage has its own policy.
  The [write guard](../../apps/server/src/auth/write.rs) also checks and locks the unrestricted
  policy for viewer mutations. Replacing the blanket denial requires real scoped reads and
  writes across every affected entry point.
- The [schema](../../packages/database/src/schema.ts) has account capabilities, content policies,
  admin restrictions, and title/tag/genre/entity/planet block tables. The
  [Accounts and Access workspace](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/admin/accounts/accounts-page.tsx)
  and [access details](https://github.com/AbdulrahmanNahhas/nahhasio/blob/221d2ff945f97d4837db72543215f21e77f154cc/apps/linux/ui/src/features/admin/accounts/account-details.tsx)
  expose inspection, with create, invite and grant/edit controls disabled. Verify every
  enforcement path before enabling a corresponding switch.
- The existing native client scopes remembered sessions and offline state to a server and
  account. The current [deployment guide](../operations/deployment.md#deployment-shape) describes
  the LAN HTTPS boundary. This is a design for a private remote pilot. Installed behavior is
  tracked in the [family-server handoff](../operations/family-server.md).

## Compose administration

Settings → Family Accounts and Viewing Restrictions use the same account selector. Administrators
can change a family account's display name and profile discoverability, allow or block its access
to the family catalog, end its sessions, or suspend and reactivate sign-in. These changes do not
edit administrator accounts, ownership, or sign-in credentials. Suspension ends existing sessions;
reactivation does not restore them. Devices can be revoked separately, except for the installation
making the request.

The viewing control uses the existing enforced full-public-catalog grant or its absence. Existing
custom policies remain visible and are preserved; their server behavior is to deny catalog access
until scoped filtering ships. Blocking server access does not remove previously downloaded files.

## How the access screen should read

In **Admin → Accounts and Access**, show an account's effective settings in three groups.
Use UI SDK controls and the same review pattern as other consequential changes.

| Group                   | Examples                                                                                                                                                                           |
| ----------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Catalog and content** | Family catalog access, maximum audience and age, four risk limits, handling of unassessed entries, and explicit exclusions.                                                        |
| **Features**            | Playback, Direct Watch, Save work metadata, device video downloads, personal lists/tracking, external library entries, family discussion, and separately authorized admin actions. |
| **At home / away**      | At-home access, remote browsing, and a distinct later permission for remote playback. Display the effective result when location and action both matter.                           |

Begin with the existing owner/admin/member model and reviewable presets for **Family member**,
**Restricted viewer**, and **Browse only**. Show what a preset changes before applying it to an
existing account. Preserve existing grants on upgrade. When a control is unavailable, explain why
and keep the inspector usable. Avoid exposing internal capability strings as primary labels. Start with grants whose server
reads and writes can both be verified. Expand the granularity one action at a time.

- **Owner protections:** Keep an owner able to recover access. For a supported change, show a
  before/after summary, confirm scope, revalidate the actor and target inside the transaction, and
  record the result. Later evaluate scoped invite links, suspension and device session revocation
  as actions in the same workspace. Prevent self-escalation or removal of the last owner.
- **Personal filters:** A viewer can choose **Hide adult audience** or similar presentation
  filters across Home, Browse and search. The preference can follow the account and be changed
  by the viewer. It narrows the authorized catalog.
- **Enforced policy:** An administrator can use the same familiar language to set a server rule.
  For example, **Exclude adult audience** hides applicable works across every viewer surface
  and denies direct links. Age and the four risk dimensions are different controls. A restricted
  account cannot loosen the administrator's limits. Consider a private request for review
  after the core controls work.
- **Review effective access:** Show a neutral preview such as how many works this account could
  browse and why a sampled work would be allowed or excluded. Label the scope and any unknown
  classification. Keep this preview admin-only and use the actual evaluator without impersonating
  the account or writing viewer history.

## Server and offline behavior

1. **Apply the rule to the data before pagination and aggregation.** Use the same account
   evaluation for Home, Browse, search, facets, counts, recommendations, calendars, personal lists,
   Work/episode details, and visible activity. Include artwork, subtitles, download manifests,
   byte ranges and source lookup in the authorization review. A hidden item should not be
   discoverable through a badge, a count difference, a known asset ID or a provider alias.
2. **Start with an audience limit and direct-link enforcement.** Add age and risk thresholds as
   the classification contract settles. For stricter profiles, propose hiding unassessed values
   when the corresponding limit is enabled, with the choice visible in the policy editor. Use
   installment-specific evidence where recorded. Decide explicitly how a mixed work is listed
   when only some installments are permitted. A permissible season must never expose a blocked
   installment or its media. Add title exclusions before more complex tag, genre or entity rules.
3. **Resolve permission before playback.** Normal catalog access, the action grant, network
   scope and whole-work source policy all apply. Direct Watch must resolve known catalog aliases
   through the same restrictions, and an external title with unknown classifications needs its
   own explicit rule. Keep Direct Watch off for restricted accounts in the first trial. Provider
   discovery and adding shared works start with administrators.
4. **Account for older clients and disconnected devices.** Invalidate relevant server and native
   caches after a policy change. Recheck session and permissions on new authenticated requests
   and when pending offline updates reconnect. Cached metadata and retained videos already on a
   disconnected device cannot be remotely recalled. Decide offline grants and expiry behavior
   before enabling persistent saves or downloads for restricted accounts. Continue to honor
   explicit sign-out and server/account scope. Verify old clients cannot broaden a newer policy.
5. **Gate each surface on acceptance.** Use disposable fixtures for owner, ordinary member,
   restricted viewer, disabled account, and revoked device. Check policy changes while a
   search, upload, or media request is in progress. Exercise a directly opened hidden work,
   reusable artwork, restricted episodes in a mixed series, a shared list, cached material and
   attempts to edit another account. Keep authorization tests alongside the normal API and
   editor test paths.

## Private browsing away from home

Propose a **remote browsing pilot**. Start with sign-in, approved catalog metadata, artwork, and
read-only navigation for explicitly granted accounts. Keep remote streaming, Direct Watch, device
downloads, admin and maintenance actions outside the first pilot. Where routine remote editing is
needed later, follow the [scoped operator CLI plan](../operations/catalog-operator.md#022-scoped-operator-cli)
and review it independently of family viewer access.

- Compare an operator-managed private network and a private authenticated gateway under the
  free shared-family constraint. Choose transport only after reviewing setup on Linux and
  Android, trust, reliability, and recovery. Preserve the existing server UUID and verified HTTPS
  identity, and keep PostgreSQL and maintenance interfaces private. Reachability alone grants no
  account permission.
- Determine the trusted at-home/away context at the server or an explicitly trusted ingress.
  A client setting, self-reported header or raw address behind a proxy is insufficient. Treat
  unknown context conservatively whenever a network-specific grant is required. Review what an account learns when access is
  denied, without exposing blocked titles or server internals.
- Test on a genuinely separate network with a granted account, an ungranted account, expired
  session, role/policy changes, reconnection, and unavailable home server. Exercise several
  concurrent viewers on the expected family workload. Before any remote video phase, measure
  home upload headroom and simultaneous authenticated video playback separately.
- Keep the early pilot authenticated and private. A viewer browser preview, a hosted read-only
  snapshot, and remote reachability to the live family server have different owners and freshness
  behavior. Evaluate any hosted snapshot against the separate private-cloud proposal.

The pilot is a proposal. Deployment, network configuration and a live cutover require separate
authorization and verification.
