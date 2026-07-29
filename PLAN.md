# PLAN.md — Notes for Android

Mobile counterpart to **Notes** (the GTK4 desktop app at
`../Simple notes desktop (server)`). Same vault, same JSON, same `labels`
field. This app is a **fork of upstream Simple Notes Sync** (Kotlin +
Compose), restyled — not a rewrite.

---

## What we are actually building

Google Keep's feel — persistent search bar, staggered colour cards, FAB —
with **our** sidebar: folders *and* tags, each showing its emoji. Collapsed,
the sidebar is a thin rail of emoji icons you tap to jump. That is the whole
idea; everything below serves it.

Decisions already made (do not re-litigate):

| Question | Answer |
|---|---|
| Base | Fork `upstream/android` into this repo |
| Rail | Always-visible ~56 dp icon rail, expands to a full drawer |
| Search | Persistent Keep-style pill bar at the top, always visible |

---

## Phase 0 — Fork and build

1. Copy `../Simple notes desktop (server)/upstream/android/` → this directory.
2. `git init`, one commit as the untouched upstream baseline. Every later
   diff is then readable as "what we changed".
3. Change `applicationId` off `dev.dettmer.simplenotes` so it installs
   alongside the original (keep the *package* name — renaming 276 files buys
   nothing). New app name + icon from the desktop `Assets/icon.png`.
4. `./gradlew assembleDebug` and install. **Nothing proceeds until a stock
   build runs on the phone and syncs against the desktop server.**

Gate: notes created on the desktop appear on the phone. If sync is broken,
fix that before touching a single Composable.

5. **Fork notice.** AGPL-3.0 requires prominent notices that this is a
   modified version. `LICENSE` is in place; still to do: a README stating
   the fork and linking upstream, and the About screen (`AboutScreen.kt`,
   `about_app_name` = "Simple Notes Sync") crediting upstream rather than
   claiming to be it.

---

## Phase 1 — The emoji/letter icon (the core primitive)

One small file, `ui/main/components/SidebarIcon.kt`, and one pure function:

```kotlin
/** Leading emoji of a folder/tag name, else its first letter uppercased. */
fun glyphFor(name: String): String
```

Rules:
- Take the first grapheme cluster (`BreakIterator.getCharacterInstance`) —
  not `first()`, or 📚 (a surrogate pair) and 👨‍👩‍👦 (a ZWJ sequence) break.
- If that cluster is pictographic (`Character.getType` = `OTHER_SYMBOL`, or
  the codepoint is in the Emoji ranges), it *is* the glyph.
- Otherwise: first letter of the name, uppercased with the **default locale
  off** (`uppercase(Locale.ROOT)`) so Greek folder names render as Greek.
- Empty/whitespace name → `"•"`.

This is the one piece of non-trivial logic in the whole plan, so it gets the
one unit test: `SidebarIconTest` with `📚 Study` → `📚`, `Δουλειά` → `Δ`,
`work` → `W`, `👨‍👩‍👦 Family` → the full ZWJ cluster, `""` → `•`.

The rail badge is that glyph in a circle, tinted with the folder colour
(`Folder.color`) when there is one. Tags have no colour → neutral surface
tint.

---

## Phase 2 — Tags exist on Android

Upstream Android has **no tag UI at all**. `Note.labels` is in the model and
round-trips through JSON and Markdown, but nothing reads it. Our desktop
sidebar is half tags, so this is real work, not a port:

1. `MainViewModel`: add `allTags: StateFlow<List<TagCount>>` — distinct
   `labels` across non-trashed notes with counts, mirroring the desktop's
   `all_tags` (archived included, trash excluded).
2. `MainViewModel`: add `currentTag: StateFlow<String?>` and filter
   `sortedNotes` by it, exactly parallel to `currentFolder`.
3. Editor: tag chips + add-tag field, mirroring the desktop editor. Writing
   `labels` is already lossless in the model layer.

Selecting a folder clears the tag and vice versa — one active target at a
time, same as the desktop sidebar. No AND-ing of folder × tag; nobody asked
for it.

---

## Phase 3 — The rail and drawer

Replace `FilterChipRow` at the top of `MainScreen` with:

- `ModalNavigationDrawer` for the expanded state (Compose gives us the scrim,
  swipe-to-open, and back handling free — do not hand-roll it).
- A permanent `Row` in the content: 56 dp `NavigationRail`-style column of
  glyph badges, then the notes pane.
- Rail order = desktop sidebar order: **All notes, Pinned, Archived, Trash**,
  divider, folders, divider, tags.
- Tap a badge → filter. Long-press a badge → its name in a tooltip, for when
  two folders share an emoji.
- The hamburger in the top bar opens the drawer: same list, with names,
  counts, and the ⋮ menus (rename/delete) that don't fit on a rail.
- Selected item: filled badge. Everything else: outline.

The rail is hidden in three places — while the editor is open, during
multi-select, and when a search query is active. Search results are global;
a folder rail next to them is a lie.

---

## Phase 4 — Search where the thumb is

You said it yourself: in Keep you ended up typing into search for
everything. So search is not a toolbar icon.

- Persistent pill `SearchBar` pinned above the grid, Keep-style, collapsing
  with scroll but one tap from anywhere.
- Types over title, body, checklist items, folder name and tags — the whole
  vault, ignoring the current filter.
- Rows show which folder/tag a hit came from, using the Phase 1 glyph. That
  is the payoff: search stays the fast path, but you still learn where things
  live, which Keep never told you.
- Existing `SEARCH_DEBOUNCE_MS` debounce stays as-is.

---

## Phase 5 — Fit and finish

- Staggered grid stays (upstream `NotesStaggeredGrid` already does Keep's
  layout). 2 columns portrait, 3 landscape.
- Tablet: rail stays permanently expanded to the full drawer above 600 dp
  width — same breakpoint idea as the desktop's 900/1200 px tiers.
- Dark mode: verify the glyph badges against `ColorPalettes.kt`, which
  already carries the shared 12-colour Keep palette.

---

## Explicitly not in v1

- Filtering by folder **and** tag at once.
- Reordering or pinning rail items — order is All/Pinned/Archived/Trash, then
  alphabetical. Add a manual order only after the rail proves too long in
  real use.
- An emoji **picker** for folders. Emoji go in the name, typed from the
  keyboard, exactly as they do today on the desktop. A picker adds a stored
  field the desktop doesn't have and the sync format doesn't carry.
- Home-screen widgets, biometric lock — upstream has them, they are untouched.

---

## Risks

- **Fork drift.** Once we edit `MainScreen.kt` and `MainViewModel.kt`, pulling
  upstream fixes gets painful. Accepted: those two files are exactly what we
  came to replace. Keep changes out of `sync/`, `models/` and `storage/` so
  the parts that talk to the desktop stay mergeable.
- **Emoji rendering** varies by OEM font. The letter fallback covers it.
- **Rail width on small phones.** 56 dp off a 360 dp screen is 15%. If two
  columns of cards get cramped, the rail becomes auto-hiding on scroll
  before we shrink the cards.
