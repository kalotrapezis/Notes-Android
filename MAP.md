# MAP.md — what the app is and how every part behaves

**Notes for Android** — a clean-room Kotlin/Compose notes app, written from
scratch, that shares one vault with the GTK4 desktop app **Notes**
(`../Simple notes desktop (server)`). The desktop app *is* the sync server
(embedded WebDAV, no Docker); this app is a WebDAV client over the same files.

This file is the **feature map**: the behaviour spec copied from the desktop
app, plus the file formats both sides must agree on byte-for-byte.
`PLAN.md` is the build order. When they disagree, MAP.md describes the target
and PLAN.md is stale.

Built as of 2026-07-31: §1–§5 and §8 all run on a real phone against the
desktop server. §6 (import) and §7 (backup) are not built — see PLAN.md.

---

## 1. The data format (non-negotiable — the desktop writes these files)

### Vault layout

```
<vault>/
  notes/                    ← MASTER. one JSON per note
    <uuid>.json
    <FolderName>/           ← folders are ONE level of subdirectory, no nesting
      <uuid>.json
    deletions.json          ← tombstone ledger (not a note; skip when scanning)
  notes-md/                 ← MIRROR, human-readable, derived. never the master
    <Title>.md
    <FolderName>/<Title>.md
```

Rules that follow from this:

- **JSON is the master, Markdown is a mirror.** Two masters means conflicts.
  Every write updates both; a read only ever trusts the JSON.
- **Folders are one level deep.** A note's folder is a string field *and* its
  directory. They must stay in agreement.
- A repeated note id (the same id in two folders, which a sync race can leave)
  collapses to the newest copy on load. It used to crash the list outright.
- Sync is **plain files over WebDAV, last-write-wins on `updatedAt`**. There
  is no custom protocol, no server-side merge, nothing to negotiate.

### `notes/<uuid>.json`

| Key | Type | Notes |
|---|---|---|
| `id` | String | UUID; also the filename |
| `title` | String | may be empty |
| `content` | String | Markdown body (text notes) |
| `createdAt` | Long | epoch **ms** |
| `updatedAt` | Long | epoch ms — the last-write-wins key |
| `deviceId` | String | stable per install |
| `syncStatus` | String enum | `LOCAL_ONLY` \| `SYNCED` \| `PENDING` \| `CONFLICT` |
| `noteType` | String enum | `TEXT` \| `CHECKLIST` |
| `checklistItems` | Array? | omitted when null |
| `checklistSortOption` | String? | `MANUAL`, `ALPHABETICAL_ASC`, `ALPHABETICAL_DESC`, `UNCHECKED_FIRST`, `CHECKED_FIRST`, `CREATION_DATE`, `CREATION_DATE_DESC` |
| `importedAt` | Long? | |
| `labels` | Array\<String\>? | **tags** |
| `color` | String? | `"#RRGGBB"` |
| `isPinned` | Bool | |
| `folderName` | String? | must match the containing directory |
| `trashedAt` | Long? | presence = in trash |
| `archivedAt` | Long? | presence = archived |

`checklistItems[]`: `id`, `text`, `isChecked`, `order`, `originalOrder`,
`createdAt`, `indentationLevel`.

**Unknown keys must round-trip.** Anything the desktop (or a future version)
writes and this app does not model is preserved verbatim on save. Silent field
loss is the single biggest data-integrity risk in a two-app shared vault — the
desktop keeps them in an `extra` map; this app does the same.

Optional fields are **omitted, not written as null** — matching the desktop's
`skip_serializing_if`.

### `notes-md/<Title>.md` — the mirror

```
---
id: <uuid>
created: <ISO8601>
updated: <ISO8601>
device: <deviceId>
type: text|checklist
sort: <checklistSortOption>     ← checklists only, when set
imported: <epoch ms>            ← when set
labels: [a, b]                  ← when non-empty
color: "#RRGGBB"                ← when set
pinned: true                    ← only when true
folder: "<name>"                ← when set
archived: <epoch ms>            ← NUMBER, not a boolean
---

# <title>

<body>
```

Emitted in exactly that key order; optional keys appear only when set. Body of
a checklist is `- [x] text` / `- [ ] text` in `order`; a multiline item writes
its extra lines indented by two spaces (the importer folds them back).
Empty body → header + single newline, no blank body block.

**Filename:** the title, keeping letters/digits of **any script** (Greek is the
common case here — an ASCII-only filter once collapsed 110 of 161 real titles
to `<uuid>.md`), dropping emoji, symbols and `/ \ : * ? " < > |`, capped at
**200 bytes** on a char boundary (a 693-byte "title" once silently failed the
255-byte filesystem limit).

### `notes/deletions.json`

Append-only ledger of `{id, deletedAt, deviceId}`. A hard delete on either
device appends here so the other device does not resurrect the note. Skip this
file when enumerating notes.

---

## 2. Views and filtering

Sidebar targets, in this order: **Home · Pinned · Archived · Trash**, then
folders, then tags.

- **Home** shows **loose notes only** — a note that lives in a folder appears
  in its folder, in its tags, and in global search, *not* in Home.
- **Archived** is distinct from trash: an archived note leaves Home, stays
  reachable, and archiving beats pinning. Hidden in folder views.
- **Trash** = `trashedAt` set. Sorted by recency only: no pin float, ignores
  the sort setting. Rows show a trash icon instead of a pin. A **Restore**
  action clears `trashedAt`; the delete action becomes "Delete permanently".
- **Retention sweep** at launch hard-deletes trash older than N days.
  Options: Never (default, `0`) / 7 / 30 / 90.
- **Tags** span everything except trash (archived included), with counts.
- One active target at a time — selecting a folder clears the tag and back.
  No folder × tag AND-ing.

### Sorting

Field: `updated` / `created` / `title` / `type` / `color`, plus an
ascending/descending toggle. Persisted. Rules:

- Pinned notes always float to the top (except in trash).
- Direction flips **only the primary key**; tie-breakers are fixed at
  updated-desc, then id.
- Colour ranks by palette order, uncoloured first.

### Search

Case-insensitive substring over **title, body, checklist item text, and
labels**. Every whitespace-separated term must match somewhere, so extra words
narrow rather than widen. Lowercasing must be Unicode-aware (Greek). Search
from Home is **global** — archived and trash included — because scoped results
next to a folder rail are a lie. Composes with the active filter otherwise.

---

## 3. Notes

- Create text note or checklist. Autosave — no save button, a "Saved"
  indicator instead. Undo/redo covers the **body only**; title, tags and colour
  have their own controls.
- Pin / unpin (re-sorts), archive / unarchive, trash, restore, delete
  permanently, empty trash (with confirmation).
- **Colour**: 12 Keep swatches + Default(clear), used both as the note's colour
  and as the list-row tint. Row text switches between dark/light by luminance.

  `Default(none)` · Red `#F28B82` · Orange `#FBBC04` · Yellow `#FFF475` ·
  Green `#CCFF90` · Teal `#A7FFEB` · Cerulean `#CBF0F8` · Blue `#AECBFA` ·
  Purple `#D7AEFB` · Pink `#FDCFE8` · Brown `#E6C9A8` · Gray `#E8EAED`

- **Row preview**: text notes show up to 3 non-blank lines, truncated at 160
  chars with `…`. Checklists show up to 3 items as `☐ item` / `☑ item`, then
  `+N more`. Relative time ("3 mins ago").
- **Tags**: chips in the editor, add/remove; deleting a tag strips the label
  from every note but keeps the notes.
- **Folders**: create, move note into, delete (notes move to top level first),
  auto-prune a folder that lost its last note.

### Checklists

- Checkbox, per-item delete, "N completed" divider with checked items below.
- Items are multiline: Enter adds a new focused item, a modifier inserts a
  newline inside the item. One item = one checked state.
- **Sort items** is a *one-time re-sort*, not a live sort mode: it rewrites
  `order` **and** `originalOrder` to the new 0..n indices — that becomes the new
  manual baseline both apps display — and records `checklistSortOption`.
  Stable over the current display order. Unknown option → `MANUAL`.
- Drag-to-reorder (desktop still lacks it; on a phone it is table stakes).

### Editor

- Markdown is the source of truth in `content`.
- Formatting toolbar that inserts markdown; on narrow widths it wraps to more
  rows rather than scrolling anything out of reach.
- **Editable live preview**: markers hidden while headings/bold/italic/
  strikethrough render in place, still directly editable. Markdown underneath
  is untouched, so sync, mirror, saves and undo all keep working.
- Placeholder over an empty body showing what the markdown does.

---

## 4. Multi-select

Long-press (or the select affordance) enters selection mode: select all/none,
and bulk **archive/unarchive** (context-aware — Archived view offers
unarchive), **move to folder**, **pin/unpin** (toggle semantics: mixed
selection → pin all; uniformly pinned → unpin all), **colour** (same swatch
grid), **trash**.

---

## 5. Sync (client side)

The desktop runs the server; this app is the client.

- WebDAV over the LAN with Basic auth. Server details come from the desktop's
  Settings → Server (name, password, port) — the desktop generates them once on
  first enable and displays them copyable, and keeps **per-network profiles**
  (a profile per SSID, auto-applied when the network changes). So on the phone,
  expect the endpoint to differ per network: store a profile per network too,
  or accept a manual endpoint switch.
- **Last-write-wins on `updatedAt`.** No merge, no vector clocks.
- Each run remembers the server's `getlastmodified` per file (`.sync-stamps.json`
  in the vault root) and skips downloading anything unchanged. Without it a
  74-note vault re-downloaded itself on every launch — minutes instead of
  seconds.
- **Saved servers** are pills under the server fields (home, work, the cafe).
  If the current one cannot be reached, sync tries the others and switches to
  whichever answers — matching on Wi-Fi name would cost a location permission
  for the same result.
- Sync fails fast: 4 s to connect, and if the phone has no network at all it
  says so without dialling. Offline, the pen used to spin for minutes — once
  per saved server.
- An unreachable server is given **2 seconds** to connect, with OkHttp's
  per-route retries off — a desktop on the same Wi-Fi answers in milliseconds,
  and everything longer is just the loading animation overstaying. Each further
  saved server costs another 2 s before sync gives up.
- The address is taken as typed: a bare `192.168.1.14` becomes
  `http://192.168.1.14/`, and a missing port is named as such rather than
  timing out silently on :80.
- Deletes propagate via `deletions.json`, never by absence.
- Local-only folders are never uploaded.
- Offline is the normal state: queue local changes, reconcile on reconnect,
  never block editing on the network.
- Default posture is safe: a client must never silently replace or delete the
  local vault, and must never compete with the server over the same vault.

---

## 6. Import

Both importers exist and are proven on the desktop; the phone can defer them,
but the formats are documented here because they define the vault's contents.

- **Google Keep Takeout `.zip`** — `Takeout/Keep/*.json`; usec→ms timestamps,
  palette name → hex, labels → tags (Keep has no folders). Verified on a real
  161-note archive: 161 imported, 0 skipped, 4 checklists, 61 coloured,
  108 labelled, 8 pinned, 116 archived, 18 untitled, 6 attachments referenced.
- **Obsidian / Markdown vault** — walks a folder, parses both frontmatter
  dialects (Keep-export and the mirror above). Import ids are **UUIDv5 of the
  vault-relative path**, so re-importing updates in place instead of
  duplicating (tradeoff: renaming a file re-imports it as a new note).
  Organise choice at import: as-is / all-tags / all-folders.
- **A stray `- [ ]` in prose does not make a checklist.** Every non-blank line
  must be a task line.

---

## 7. Backup

Whole-vault `.zip` export, vault-relative paths, skipping unreadable entries.
Default name `notes-backup-YYYY-MM-DD.zip`. Read-only over the vault.

---

## 8. This app's own shape (what the desktop cannot give us)

- **Keep's feel**: persistent search pill at the top, staggered colour cards,
  FAB.
- **The sidebar rail** — the reason for a custom client. Always-visible ~56 dp
  rail of glyph badges: the leading **emoji** of a folder/tag name, else its
  first letter uppercased. Tap to jump. It expands into a full drawer with
  names, counts and per-row menus.
  - Glyph rules: the **first emoji anywhere in the name** wins — real folders
    read `Ιατρικά 🩺`, with the emoji trailing, so a leading-character rule
    turned every one of them into an anonymous Greek letter. Scan by grapheme
    cluster (`BreakIterator`, not `first()` — 📚 is a surrogate pair, 👨‍👩‍👦 a
    ZWJ sequence, 🛍️ carries a variation selector); no emoji → first letter
    `uppercase(Locale.ROOT)` so Greek stays Greek; blank name → `•`.
  - A collapsed badge also carries a small **folder** or **tag** corner mark,
    since a column of bare letters says nothing about which section it is in.
  - Badge tinted with the folder colour when there is one; tags get a neutral
    tint.
  - Selected = filled badge, others outline. Long-press shows the full name.
  - Hidden while the editor is open, during multi-select, and while a search
    query is active.
- Material 3 + dynamic colour, light/dark following the system.
- **Pull down to sync**, with a written-by-hand loading animation (a pen
  scribbling on a sheet) and a snackbar carrying the result or the real error.
- **New** opens into pill buttons above itself (note · checklist · new folder);
  that menu is the only place new-folder lives.
- The editor is never tinted with the note's colour — theme text over a Keep
  pastel is unreadable. Colour shows on list cards, and as one dot in the
  editor's bottom bar.
- Editor order, top to bottom: title · body · tags · format bar · keyboard.
- **Read view** (app-bar toggle, text notes only) renders the Markdown instead
  of showing its markers: headings, bold/italic/strike/code, bullets, numbered
  lists, task boxes, quotes, fenced blocks. Tap the text to go back to editing.
  Hand-rolled in `ui/Markdown.kt` — no Markdown dependency for one subset.
- On a coloured list card the pin, trash and checklist icons take the same
  black/white contrast decision as the title text.
- Multi-select shows just the count; the label crowded out the actions.
- **Home splits into Pinned and Others** when it holds both; every other view is
  one subject already, and trash ignores pinning.
- The list header carries the app name and the running version/build number.
- Folder rows show their note count, like tags.
- Wide screens: **split view** — list on the left, editor on the right, the open
  note outlined in the list. Below that width the editor still takes the screen.

### Wide screens

Where the window is at least 720 dp wide — a tablet, or a phone in landscape —
the drawer header offers a **pin**. Unpinned it stays a normal modal drawer,
scrim and all: the dimming is what says it is floating over the notes. Pinned,
it becomes part of the layout — no scrim, the grid sits beside it, and the icon
rail disappears rather than repeat the same list twice. The choice persists.

Once the list and the editor can both be useful — 700 dp left after the sidebar
takes its share — opening a note **splits the pane** instead of taking the
screen: list on the left, editor on the right, the open note outlined in the
list, and "Pick a note, or start a new one" when nothing is open. Narrower than
that, the editor is still the whole screen, as on a phone.
- Adding a tag offers the vault's existing tags first, then a field for a new
  one, so a tag does not end up with three spellings.
- The four fixed views use drawn icons, not emoji — emoji render at the mercy
  of the system font and never looked like one set.

---

## 9. Deliberately out of scope

- **No calendar/`.ics` export.** Outside the purpose of a notes app.
- **No nested folders.** The shared format is one level; inventing depth breaks
  the desktop.
- **No second sync protocol.** Files over WebDAV, or nothing.
- **Attachments (images/files) are deferred** on both sides — Keep's
  `keepAttachments` and Obsidian `![[...]]` are currently parked as metadata
  and resolve to nothing. Do not half-implement them.
