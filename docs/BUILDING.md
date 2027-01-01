# Building Sessions

You need JDK 21 and the Android SDK (platform 37). Android Studio finds the SDK by itself. On the command line, set `ANDROID_HOME`, or put `sdk.dir=/path/to/sdk` in `local.properties`.

```sh
./gradlew testDebugUnitTest   # unit tests; the first run downloads an Android for them (about 200 MB)
./gradlew assembleDebug       # app/build/outputs/apk/debug/
./gradlew assembleRelease     # shrunk, app/build/outputs/apk/release/
```

## How the code is laid out

Kotlin, Jetpack Compose with Material 3, Glance for the widgets, Room and DataStore for storage.

| Package | What it holds |
| --- | --- |
| `domain` | Plain rules and arithmetic, unit-tested: reading days, goals, pace, history, reports |
| `data` | Database, settings, backups, and book lookups |
| `timer` | The clock, its notification and alarms |
| `ui` | The app's screens and sheets |
| `widget` | The home-screen widgets |

Every tap goes through `TimerRepository`, the only code that changes the clock. Then the notification, alarms and widgets are redrawn from the database. [How Sessions saves battery](battery_optimization_guide.md) explains how the clock runs without a service.

## Signing a release

Create `keystore.properties` in the project folder. Git ignores it, and it must never be committed.

```
storeFile=../my-release-key.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without this file, the release APK is signed with your debug key, and Gradle prints a warning. Android only installs an update over an app signed with the same key, so your own build can't replace one from the Releases page. Save a backup in the app and uninstall it first.

## Windows user folder with a space in its name

Gradle can fail with a socket error, because its temporary folder is inside the user folder. Point it at a folder without spaces that exists, such as `C:\tmp` (PowerShell):

```powershell
$env:TMP = "C:\tmp"; $env:TEMP = "C:\tmp"
$env:GRADLE_OPTS = "-Djdk.net.unixdomain.tmpdir=C:/tmp -Djava.io.tmpdir=C:/tmp"
.\gradlew "-Dorg.gradle.jvmargs=-Xmx3g -Dfile.encoding=UTF-8 -Djdk.net.unixdomain.tmpdir=C:/tmp -Djava.io.tmpdir=C:/tmp" assembleDebug
```
