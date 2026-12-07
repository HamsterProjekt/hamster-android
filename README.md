# Hamster for Android

An Android companion to [HamsterProjekt](https://github.com/HamsterProjekt)'s
Hamster time tracker. It reads and writes the same Markdown files as the
desktop service's Markdown backend, so the phone and the desktop share one
set of activities.

It is part of HamsterProjekt, and is not an official Project Hamster release.

## What it does (v0.1)

- Start an activity in the Hamster syntax, with autocompletion of
  activities and tags: `coding@work, login bug, #backend`, `-10 email@work`
  (ten minutes ago), `9:00 - 10:30 meeting@work`.
- See the current activity and its elapsed time; stop it.
- Today's facts, and any earlier day: edit, delete, continue.
- Time per category and the day's total.
- The Hamster day start (5:30 by default), as on the desktop.

Reports and charts are not in this version.

## Where the data is

| Storage | Files on the phone | Sync |
|---|---|---|
| This device | app storage | none |
| Folder on this device | a folder you pick | by another app (Syncthing, Nextcloud...) |
| Google Drive | app cache | Drive API, every 15 min and after each change |
| OneDrive | app cache | Microsoft Graph, idem |
| Dropbox | app cache | Dropbox API, idem |

The cloud folder is the desktop's `~/.local/share/hamster/markdown/`, synced
to the cloud by a desktop client (see [docs/cloud-setup.md](docs/cloud-setup.md)).

The files:

    activities.md   categories, activities, tags
    2026-11.md      facts, one file per month

    ## 2026-11-11

    - 09:00 - 10:30 coding@work, login bug, #backend #billable
    - 11:00 meeting@work

Lines that are not facts are kept as they are, so the files can still be
edited by hand.

How changes made on both sides are reconciled is in
[docs/adr-0001-storage-and-sync.md](docs/adr-0001-storage-and-sync.md).

## Building

Requirements: JDK 17 or later (with `javac`), the Android SDK (platform 37.2, build-tools 37).

    echo "sdk.dir=$HOME/Android/Sdk" > local.properties
    cp oauth.properties.example oauth.properties   # fill in for OneDrive and Dropbox
    ./gradlew assembleDebug
    ./gradlew testDebugUnitTest

The APK is in `app/build/outputs/apk/debug/`.

## Same format as the desktop

The Markdown format is ported from `src/hamster/storage/markdown.py` and
`src/hamster/lib/{parsing,datetime,fact}.py` of
[HamsterProjekt/hamster](https://github.com/HamsterProjekt/hamster).
`tools/generate_golden.py` runs the desktop code over a corpus of lines,
facts, month files and activity indexes; `FormatParityTest` checks that the
Kotlin port reads and writes them identically. Run it again when the desktop
format changes:

    python3 tools/generate_golden.py ../hamster/src
    ./gradlew testDebugUnitTest

## Licence

GPL-3.0-or-later, as Hamster.
