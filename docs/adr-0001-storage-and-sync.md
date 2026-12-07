# ADR 0001: Storage and sync of the Android app

## Status

Accepted (2026-12-07).

## Context

The Android app must work with the same activities as the desktop Hamster
of HamsterProjekt, which keeps them in Markdown files (`activities.md` and
one file per month) when its Markdown backend is used. The user wants to keep
them on the phone only, or in Google Drive, OneDrive or Dropbox.

The desktop does not sync anything itself: a sync client on the desktop
copies the folder to and from the cloud. Both sides may change the same
month file between two syncs, for example by stopping the same ongoing
activity.

Options for reaching the clouds:

1. **The providers' APIs**, behind one interface. Background sync, and
   conditional writes against each file's revision. Needs one OAuth
   registration per provider.
2. **The Android file picker** (Storage Access Framework), with the
   providers' apps as document providers. No OAuth work, but Drive, OneDrive
   and Dropbox do not reliably give access to a folder (only to single
   files), nor sync in the background.

## Decision

- The app always works on a **working copy** on the phone, and parses and
  writes it with a Kotlin port of the desktop's Markdown format. A golden
  test checks it against the desktop's Python code.
- Storage options: this device; a folder on the device picked with the file
  picker (for Syncthing and the like); and **Google Drive, OneDrive and
  Dropbox through their APIs** (option 1), behind `RemoteFolder`.
- A **sync engine** keeps, per file, the content and remote revision of the
  last sync (the base). Changed on one side: copied. Changed on both:
  **merged fact by fact**: the remote file, minus the facts the phone
  removed since the base, plus those it added; a fact stopped on one side
  and ongoing on the other keeps the stopped version. Writes are conditional
  on the remote revision: a write that would overwrite someone else's change
  becomes a merge on the next round.
- Sync runs a few seconds after each change, every 15 minutes, and when the
  app comes to the front (WorkManager, network required).

## Consequences

Easier:

- The app works offline; sync is a background matter.
- No change to the desktop: it keeps reading and writing its files.
- Concurrent changes on phone and desktop are merged instead of one side
  losing its changes, and no "conflicted copy" files appear.
- Adding a storage is one `RemoteFolder` implementation.

Harder:

- Three OAuth registrations to make and keep (docs/cloud-setup.md).
  Google's `drive` scope is restricted: publishing the app widely needs
  Google's verification.
- Google Drive has no conditional writes: the revision is checked just
  before writing, leaving a short window for a lost update.
- The Kotlin port must follow the desktop format; the golden test only
  catches the cases it contains.
- The merge works at fact level: two different edits of the same fact on
  both sides keep both versions (they show as two facts to clean up), and
  lines that are not facts come from the remote side.
- With the desktop's own sync client in between, the phone sees desktop
  changes only once that client has uploaded them.
