# Notes for Android

A Kotlin/Compose notes app that shares one vault with **Notes**, the GTK4 Linux
desktop app that also acts as the sync server (embedded WebDAV, no Docker).

This is an **independent implementation** of that on-disk format, written from
scratch — not a fork. The format itself originates with
[inventory69/simple-notes-sync](https://github.com/inventory69/simple-notes-sync),
whose JSON field names and Markdown mirror this app reproduces so the same
files stay readable by every app that speaks it.

## Showcase

Screenshots are from a demo vault, not anyone's real notes.

| | |
|---|---|
| <img src="docs/screenshots/01-home.png" alt="Home: coloured note cards beside an icon rail of folders and tags" width="420"> | <img src="docs/screenshots/02-sidebar.png" alt="The sidebar open, showing folders and tags with counts" width="420"> |
| <img src="docs/screenshots/03-editor.png" alt="The editor with a Markdown format bar above the keyboard" width="420"> | <img src="docs/screenshots/04-read-view.png" alt="Read view: the same note with its Markdown rendered" width="420"> |

<img src="docs/screenshots/05-tablet.png" alt="On a tablet: pinned sidebar, note list, and the editor side by side" width="860">

- [MAP.md](MAP.md) — the spec: file formats and how every feature behaves.
- [PLAN.md](PLAN.md) — build order and the gate for each phase.

## Credits

Not a fork — no upstream source was copied into this repository, and the
Compose UI, storage layer and WebDAV client here were written from scratch.
What *is* borrowed is the thing that matters most: the **on-disk format**.

- [inventory69/simple-notes-sync](https://github.com/inventory69/simple-notes-sync)
  (AGPL-3.0) defines the vault this app reads and writes: the `notes/<uuid>.json`
  field names and enum spellings, the `notes-md/` Markdown mirror with its
  frontmatter key order, the one-level folder layout, and the
  `notes/deletions.json` tombstone ledger. Those choices are reproduced here
  deliberately, so one vault stays usable by either app.
- **Notes** for Linux (the GTK4 desktop app in this project's sibling
  directory) is the sync server and the source of this app's feature spec —
  views, sorting, search scope, retention and colour palette all follow it.

This app is released under the same licence as the format it speaks.

Licensed AGPL-3.0 (see [LICENSE](LICENSE)).

## Build

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug
```
