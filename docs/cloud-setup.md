# Setting up the cloud storages

The app talks to Google Drive, OneDrive and Dropbox directly. Each provider
needs the app registered once, by whoever builds it. The registrations are
free. Nothing secret goes into the app: all three use OAuth for installed
apps (PKCE or platform sign-in), without a client secret.

Values go into `oauth.properties` (git-ignored), copied from
`oauth.properties.example`.

You need the SHA-1 and the signature hash of the certificate the APK is
signed with. For the debug builds, that is `~/.android/debug.keystore`:

    keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android | grep SHA1
    keytool -exportcert -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android | openssl sha1 -binary | openssl base64

The first is the SHA-1 (Google), the second the signature hash (Microsoft).
A release build signed with another key needs its own values registered too.

## Google Drive

1. In the [Google Cloud console](https://console.cloud.google.com/), create
   a project and enable the **Google Drive API**.
2. Configure the **OAuth consent screen** (External, testing). Add the scope
   `https://www.googleapis.com/auth/drive` and add your Google account as a
   test user.
3. Create an **OAuth client ID** of type **Android**: package
   `io.github.hamsterprojekt.hamster`, and the SHA-1 above.

Nothing goes into `oauth.properties`.

The app needs the full `drive` scope to see files written by the desktop
(the narrower `drive.file` scope only sees files the app created itself).
Google classes that scope as restricted: fine for you and up to 100 test
users, but publishing the app for everyone needs Google's verification and
a security assessment.

## OneDrive

1. In [Microsoft Entra](https://entra.microsoft.com/) > App registrations,
   create a registration. Supported account types: **accounts in any
   organizational directory and personal Microsoft accounts**.
2. Authentication > Add a platform > **Android**: package
   `io.github.hamsterprojekt.hamster`, and the signature hash above.
3. API permissions: Microsoft Graph, delegated, **Files.ReadWrite**.
4. In `oauth.properties`:

       microsoft.clientId=<Application (client) ID>
       microsoft.signatureHash=<signature hash, as entered>

A work or school tenant may require an administrator's consent for
Files.ReadWrite.

## Dropbox

1. In the [Dropbox App Console](https://www.dropbox.com/developers/apps),
   create an app with **Scoped access** and **Full Dropbox** (an "App folder"
   app could not see the folder the desktop client syncs).
2. Permissions: `files.metadata.read`, `files.content.read`,
   `files.content.write`. Submit.
3. In `oauth.properties`:

       dropbox.appKey=<App key>

A new Dropbox app is in development mode, limited to 500 users; you can
apply for production later.

## The desktop side

The phone syncs with a folder in the cloud; the desktop must sync the same
folder with `~/.local/share/hamster/markdown/` (or point the Hamster service
at the synced folder: the `markdown-directory` setting).

| Storage | Desktop client on Linux |
|---|---|
| Dropbox | the official Dropbox client |
| OneDrive | [abraunegg/onedrive](https://github.com/abraunegg/onedrive) |
| Google Drive | no official client: rclone `bisync`, or KDE's kio-gdrive |
| Folder on the device | Syncthing, Nextcloud... on both sides |

Set the folder in the app's settings to the path of that folder in the
cloud storage, for example `Hamster` or `Apps/hamster/markdown`.
