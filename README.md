# Hamster for Android

[![Build](https://github.com/HamsterProjekt/hamster-android/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/HamsterProjekt/hamster-android/actions/workflows/build.yml?query=branch%3Amain)
[![Quality gate status](https://sonarcloud.io/api/project_badges/measure?project=HamsterProjekt_hamster-android&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=HamsterProjekt_hamster-android)
[![Security Rating](https://sonarcloud.io/api/project_badges/measure?project=HamsterProjekt_hamster-android&metric=security_rating)](https://sonarcloud.io/summary/new_code?id=HamsterProjekt_hamster-android)
[![Reliability Rating](https://sonarcloud.io/api/project_badges/measure?project=HamsterProjekt_hamster-android&metric=reliability_rating)](https://sonarcloud.io/summary/new_code?id=HamsterProjekt_hamster-android)
[![Maintainability Rating](https://sonarcloud.io/api/project_badges/measure?project=HamsterProjekt_hamster-android&metric=sqale_rating)](https://sonarcloud.io/summary/new_code?id=HamsterProjekt_hamster-android)
[![CodeQL](https://github.com/HamsterProjekt/hamster-android/actions/workflows/github-code-scanning/codeql/badge.svg)](https://github.com/HamsterProjekt/hamster-android/actions/workflows/github-code-scanning/codeql)
[![OpenSSF Scorecard](https://api.scorecard.dev/projects/github.com/HamsterProjekt/hamster-android/badge)](https://scorecard.dev/viewer/?uri=github.com/HamsterProjekt/hamster-android)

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

## Screenshots

With sample data. Today's activities, with the one running at the top, and
the settings, where the storage is chosen:

<img src="docs/screenshots/today.png" alt="Today: the running activity with a Stop button, the entry field, and today's activities with their times, tags and a continue button" width="300"> <img src="docs/screenshots/settings.png" alt="Settings: the storage (this device, a folder, Google Drive, OneDrive, Dropbox) and the day start" width="300">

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

## Releases

Signed APKs are on the
[releases page](https://github.com/HamsterProjekt/hamster-android/releases),
each with its SHA-256. Check it before installing:

    sha256sum -c hamster-0.1.0.apk.sha256

To make a release, set `versionName` (and raise `versionCode`) in
`app/build.gradle.kts`, merge, then tag and push:

    git tag -s v0.1.0 -m "HamsterProjekt for Android 0.1.0"
    git push origin v0.1.0

`.github/workflows/release.yml` checks that the tag matches `versionName`,
builds, signs with the release key from the repository secrets
(`RELEASE_KEYSTORE`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`,
`RELEASE_KEY_PASSWORD`), verifies the signature and publishes the release.

To sign a release build locally, set the same values in the environment:

    export HAMSTER_KEYSTORE_FILE=~/.android/hamsterprojekt-release.jks
    export HAMSTER_KEY_ALIAS=hamsterprojekt
    read -rs HAMSTER_KEYSTORE_PASSWORD; export HAMSTER_KEYSTORE_PASSWORD
    ./gradlew assembleRelease

Without `HAMSTER_KEYSTORE_FILE` the release APK is left unsigned.
Keep a copy of the keystore and its password somewhere safe: an update must
be signed with the same key, or Android will not install it over the old app.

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

## Security

Please report vulnerabilities privately, as [SECURITY.md](SECURITY.md) says,
not in public issues.

These checks run on every pull request and on `main`; the badges at the
top show their current state.

| Check | What it looks at | Results |
|---|---|---|
| [SonarQube Cloud](https://sonarcloud.io/summary/overall?id=HamsterProjekt_hamster-android) | bugs, vulnerabilities, security hotspots, coverage, duplication | public |
| CodeQL, GitHub code scanning (extended queries) | Kotlin, Python, GitHub Actions workflows | [code scanning](https://github.com/HamsterProjekt/hamster-android/security/code-scanning) (maintainers) |
| [OpenSSF Scorecard](https://scorecard.dev/viewer/?uri=github.com/HamsterProjekt/hamster-android) | how the repository is run: branch protection, pinned actions, token permissions, reviews | public; findings also in code scanning |
| Dependabot | known vulnerabilities in dependencies, and update pull requests for them (Gradle and GitHub Actions) | [Dependabot alerts](https://github.com/HamsterProjekt/hamster-android/security/dependabot) (maintainers) |
| Secret scanning, with push protection | credentials committed by mistake; pushes that contain one are refused | maintainers |
| DCO | a `Signed-off-by:` line on every commit | each pull request |

Every action in the workflows is pinned to a commit, and the workflows get a
read-only token unless a job needs more.

### Scan results, 7 December 2026

SonarQube Cloud, whole code base:

| Quality gate | Lines | Bugs | Vulnerabilities | Hotspots | Code smells | Coverage | Duplication |
|---|---|---|---|---|---|---|---|
| none yet² | 2,759 | 0 | 1 | 0 | 0 | not measured | 0.0 % |

² SonarQube Cloud analyses this repository automatically, without the
tests; it has no new-code period yet, so the gate has no result.

Open findings of all scanners. Dependabot and secret scanning have none.

| Scanner | Severity | Where | What |
|---|---|---|---|
| SonarQube Cloud | minor | `app/src/main/AndroidManifest.xml:18` | clear-text HTTP is allowed by default on older Android versions; the app's own addresses are all HTTPS, but it does not forbid HTTP |
| CodeQL | medium | `.github/workflows/build.yml` | actions referenced by tag, not commit. Fixed: pinned |

These are a snapshot; the badges and the linked pages are current.

## Licence

GPL-3.0-or-later, as Hamster.
