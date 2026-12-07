# Security policy

## Reporting a vulnerability

Please don't report security problems in public issues or discussions.

Report them privately instead: open the repository's
[Security tab](https://github.com/HamsterProjekt/hamster-android/security)
and choose **Report a vulnerability**. Only the maintainers can see the
report, and we can work on a fix and an advisory together there.

Please include:

- what the problem is, and what an attacker could do with it
- the steps to reproduce it, or a proof of concept
- the version (the APK, or the commit), the Android version and the storage
  you use

We will reply within a week, and keep you informed until it is fixed. Unless
you prefer otherwise, we credit you in the advisory.

## Supported versions

The `main` branch gets security fixes, and so will the latest
[release](https://github.com/HamsterProjekt/hamster-android/releases) once
there is one.

## Scope

This policy covers the code in this repository, for example:

- the app, and the Markdown files it reads and writes
- the sign-in to Google Drive, OneDrive and Dropbox, and the tokens it keeps
- the GitHub Actions workflows

Report problems in other projects to them:

- [hamster](https://github.com/HamsterProjekt/hamster), for the desktop
  service and the Markdown format it defines
- Google, Microsoft and Dropbox, for their services and sign-in libraries
- the libraries that the app uses, such as Jetpack Compose and OkHttp

## How the code is checked

Every pull request and every push to `main` is checked by SonarQube Cloud,
by CodeQL (GitHub code scanning, extended queries) and by OpenSSF Scorecard.
Dependabot reports vulnerable dependencies and opens pull requests to update
them. Secret scanning watches for credentials, and push protection refuses
pushes that contain one. The current results are in the README's
[Security](README.md#security) section.
