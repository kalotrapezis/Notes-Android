# PLAN.md — build order

Clean slate as of **2026-07-30**: the upstream Simple Notes Sync fork was
removed from the working tree (still in history at `b6c6d45` if a reference is
ever wanted). Kept: `LICENSE` (AGPL-3.0), the Gradle wrapper, `.gitignore`,
`.editorconfig`.

`MAP.md` is the spec — what every feature does and the exact file formats.
This file is only the order of work and the gates between phases.

Stack: Kotlin, Jetpack Compose, Material 3, `kotlinx.serialization`, OkHttp for
WebDAV, `SharedPreferences` for the handful of settings. No Room — the vault on
disk *is* the database, same as the desktop; a second store means a second
source of truth.

The vault lives in app-internal storage (`filesDir/vault`) and reaches the
desktop over WebDAV. No SAF tree picker: the phone does not share a filesystem
with the desktop, so a user-picked folder would buy nothing but permission
prompts.

---

## Ground rules

1. **The format is the contract.** Every phase that touches storage keeps
   unknown JSON fields round-tripping and keeps the Markdown mirror
   byte-identical to `MAP.md §1`. A round-trip test guards this from Phase 1
   onward — it is the one test that can never be dropped.
2. **Test against a real vault copy, never the real vault.** The user's notes
   include password, medical and banking folders. Never copy personal notes
   into this repo (see the desktop's security notes).
3. Each phase ends at a **gate** that a human can check on a real phone. No
   phase starts before the previous gate passes.
4. Ship a debug APK to the phone at every gate. Emulator-only claims are not
   evidence.

---

## Phase 0 — An app that launches

Scaffold a fresh single-module Compose app.

- `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`,
  `gradle/libs.versions.toml`, `AndroidManifest.xml`, one `MainActivity` with a
  Material 3 theme and a placeholder screen.
- `applicationId`: `dev.local.notes` — deliberately not upstream's
  `dev.dettmer.simplenotes`, so both can be installed side by side.
- Icon from the desktop's `Assets/icon.png`.
- README stating what this is, that it shares a vault with the desktop app, and
  that it is an independent implementation of the same on-disk format (not a
  fork — no AGPL fork-notice obligation, but credit
  `inventory69/simple-notes-sync` as the origin of the format).

**Gate:** ✅ `./gradlew assembleDebug` installs and opens (emulator `books_tablet`, API 36).

---

## Phase 1 — Model and store (no UI)

The whole of `MAP.md §1`, headless.

- `Note`, `ChecklistItem`, `NoteType`, `SyncStatus` with the exact JSON names;
  unknown keys captured in an `extra: Map<String, JsonElement>` and written
  back verbatim; optional fields omitted, never null.
- `toMarkdown()` and `markdownFilename()` — Unicode-keeping, 200-byte cap.
- Store over a chosen vault directory (SAF tree URI): load one folder level
  deep, atomic write + mirror, folder create/move/delete/prune, trash vs hard
  delete, `deletions.json` append, retention sweep, stable `deviceId`.
- `preview()`, relative time, luminance check.

**Tests (the only ones that must exist at this depth):**
round-trip a JSON blob with unknown fields → byte-identical output; a note with
colour+pin+folder+archive+labels survives a Markdown mirror round trip; Greek
and 693-byte titles produce sane filenames; checklist sort rewrites `order` and
`originalOrder`.

**Gate:** ✅ 16 unit tests green, and on-device the app writes JSON + mirror in
the documented shape (verified with `adb run-as … cat`). Not yet run against a
copy of the real desktop vault — that check belongs with Phase 3, and the real
vault holds password/medical/banking notes, so it is copied nowhere.

---

## Phase 2 — List, editor, and the rail

The screen, against local files only. Sync comes later; an app that cannot
edit offline is not worth syncing.

1. Note list: staggered colour cards, previews, relative time, FAB, persistent
   search pill (`MAP.md §2` search semantics), sort control.
2. Editor: title, markdown body, autosave + "Saved", undo/redo on the body,
   colour swatches, pin, archive, trash/restore, tag chips.
3. Checklist editor: check, delete, multiline items, completed divider,
   one-time sort, drag-to-reorder.
4. **The rail** (`MAP.md §8`) — `glyphFor(name)` first, with its unit test
   (`📚 Study`→`📚`, `Δουλειά`→`Δ`, `work`→`W`, ZWJ family → whole cluster,
   `""`→`•`), then the 56 dp badge column and the expandable drawer. Hidden in
   editor / multi-select / active search.
5. Views: Home (loose only), Pinned, Archived, Trash + retention, folders,
   tags with counts.
6. Multi-select bar (`MAP.md §4`).

**Gate:** ✅ driven on the emulator: create note + checklist, autosave to JSON
and mirror, checkbox persists, bulk colour, folder create (appears in the rail
at once), search (hides the rail), trash → restore, drawer with folder menus.
Still unproven: a full day of real use, and a desktop app reading these files.

**Deferred out of Phase 2** (none blocks sync):
- Editable live preview — plain Markdown editing plus the insert toolbar ships
  first; the preview is a large piece of work on its own.
- Undo/redo buttons — Compose's text field already undoes with Ctrl+Z; add
  buttons only if the phone keyboard makes that unreachable in practice.
- Checklist drag-to-reorder, and long-press tooltips on rail badges.

---

## Phase 3 — Sync

WebDAV client against the desktop server (`MAP.md §5`).

- Endpoint + Basic credentials, connection test, per-network profile so
  switching Wi-Fi does not mean retyping a host.
- Pull/push with last-write-wins on `updatedAt`; `deletions.json` respected in
  both directions; offline queue; never block editing on the network.
- Explicit conflict surface for `CONFLICT` rather than silent overwrite.

**Gate:** ✅ driven against a stand-in WebDAV server (`scratchpad/davtest.py`,
same verbs as the desktop's): push of two notes + mirrors, pull of a
server-written Greek note into a new folder, a server-side `deletions.json`
entry removing that note from the phone, and last-write-wins proven in both
directions. An unknown field (`reminderAt`) survived the phone round trip.
Not yet run against the real desktop app — that is the remaining check.

**Deferred out of Phase 3:**
- Per-network profiles — reading the SSID needs location permission on modern
  Android; revisit only if switching networks proves annoying in practice.
- An explicit CONFLICT screen. The contract is last-write-wins, and inventing a
  merge UI the desktop does not have would put the two apps out of step.

---

## Phase 4 — Import and backup

Keep `.zip`, Obsidian vault, whole-vault `.zip` export (`MAP.md §6–7`). Dry-run
summary before any write, automatic backup first, idempotent on re-run.

**Gate:** the real 161-note Keep archive imports to the same counts the desktop
produced.

**Not started — and deliberately last.** Importing happens once, on the machine
that holds the archive, and the results reach the phone through sync. Build this
only if importing from the phone turns out to be something you actually want.

---

## Deferred, on purpose

- Attachments / images — parked on both sides; do not half-build them.
- Biometric or PIN lock, home-screen widgets, HTML-paste conversion — real
  Android features, but none of them is why this app exists.
- Nested folders, a second sync protocol, `.ics` export — see `MAP.md §9`.
