# Contributing to hamster-android

Thanks for helping. This repository has the Android app, which works on the same Markdown files as the desktop. It is part of
[HamsterProjekt](https://github.com/HamsterProjekt), a fork of
[Project Hamster](https://github.com/projecthamster/hamster), and is not an
official Project Hamster release. The organization-wide guide is
[HamsterProjekt/.github](https://github.com/HamsterProjekt/.github/blob/main/CONTRIBUTING.md);
this file adds what is particular to this repository.

## Reporting problems

Open an issue in this repository's
[Issues](https://github.com/HamsterProjekt/hamster-android/issues). Say which version
or commit you run, and how you installed it. Problems with the desktop service or the Markdown format belong in [hamster](https://github.com/HamsterProjekt/hamster/issues).

Security problems are not reported in issues: see [SECURITY.md](SECURITY.md).

## Sending changes

1. Fork the repository and make a branch: `feat/<topic>` or `fix/<topic>`.
2. Keep the change small. One fix or feature per pull request.
3. Add or update tests, and run them (below).
4. Sign off every commit (`git commit -s`), see [Signing off](#signing-off).
5. Explain in the pull request what changes and why.

`main` only takes pull requests, and only those that pass the checks:
the tests, the DCO check, and the code scanning (SonarQube Cloud, CodeQL,
OpenSSF Scorecard). A pull request should not add new findings.

Commit subjects name the area and say what changes, for example
`Service: tell which storage it uses (GetStorage)`. The body says why, in
plain sentences, wrapped at 72 characters.

## Building and testing

You need JDK 17 or later (with `javac`) and the Android SDK, platform 37.2.

```bash
./gradlew assembleDebug
```

```bash
./gradlew testDebugUnitTest
```

Never commit `local.properties` or `oauth.properties`: they hold your SDK
path and your cloud app keys.

## Rules

- Read and write the Markdown files byte for byte as hamster's
  `src/hamster/storage/markdown.py` does. Lines that are not activities are
  kept as they are, so the files stay editable by hand.
- When the desktop format changes, generate the golden data again and run
  the tests:

  ```bash
  python3 tools/generate_golden.py ../hamster/src
  ```

- Keep the `activity@category, description, #tag` input syntax as on the
  desktop.

## Signing off

Every commit must be signed off. By signing off you certify the
[Developer Certificate of Origin](https://developercertificate.org/): that you
wrote the change, or otherwise have the right to submit it under the
repository's licence. `git commit -s` adds the line, with the name and e-mail
of the commit's author:

    Signed-off-by: Your Name <you@example.org>

The "DCO" check of a pull request fails if a commit lacks it. To sign off the
commits already on your branch:

```bash
git rebase --signoff main
```

```bash
git push --force-with-lease
```

## Licence

Contributions are licensed under the GNU GPL, version 3 or later, like the
rest of the project.
