# Building Sessions

You need JDK 21 and the Android SDK (platform 37). Android Studio finds the SDK by itself. On the command line, set `ANDROID_HOME`, or put `sdk.dir=/path/to/sdk` in `local.properties`.

```sh
./gradlew testDebugUnitTest   # unit tests; the first run downloads an Android for them (about 200 MB)
./gradlew assembleDebug       # app/build/outputs/apk/debug/
./gradlew assembleRelease     # shrunk, app/build/outputs/apk/release/
```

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
