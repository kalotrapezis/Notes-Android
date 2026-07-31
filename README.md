# Notes for Android

A Kotlin/Compose notes app that shares one vault with **Notes**, the GTK4 Linux
desktop app that also acts as the sync server (embedded WebDAV, no Docker).

This is an **independent implementation** of that on-disk format, written from
scratch — not a fork. The format itself originates with
[inventory69/simple-notes-sync](https://github.com/inventory69/simple-notes-sync),
whose JSON field names and Markdown mirror this app reproduces so the same
files stay readable by every app that speaks it.

- [MAP.md](MAP.md) — the spec: file formats and how every feature behaves.
- [PLAN.md](PLAN.md) — build order and the gate for each phase.

Licensed AGPL-3.0 (see [LICENSE](LICENSE)).

## Build

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug
```
