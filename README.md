# fanime for Android

The native Android app (named **FA** on the phone) of [fanime](../fanime-web), the anime server on the home network. Plain Java and Android
views, with no libraries and no Gradle. It runs on Android 7.0 (API 24) and later.

## What it does

- Shows your lists from the server and how full its disk is.
- Searches for anime, and adds it to or removes it from My List.
- Asks the server to download episodes, and shows the state of each one.
- Plays downloaded episodes, with speed control, previous and next episode, and skip times.
- Plays an episode while it is still downloading. You can jump as far as the downloaded part goes, the lighter line on the seek bar.
- Is a remote control for the web page: tap the cast icon and scan the QR code the page shows, or type its six digits. A
  downloaded episode then plays on the web page. The phone's volume buttons change the page's volume.
- Changes server settings, such as the speed limit and automatic downloads.

The server address starts as `http://192.168.0.42:3002`; change it in the app's settings. The phone must be on the home network, and
the connection is plain HTTP.

## Files

All code is in `src/id/situs/fanime/`.

| File | What it is |
|---|---|
| `ApiClient.java` | Calls to the server, and the default address |
| `MainActivity.java` | Lists and settings |
| `SearchActivity.java` | Search |
| `AnimeActivity.java` | One anime and its episodes |
| `PlayerActivity.java` | The video player |
| `ScanActivity.java`, `QrReader.java` | Scans the web page's code. The reader is our own and reads only that kind of code (version 2, level M) |
| `Remote.java`, `RemoteActivity.java` | The connection to the web page, and the remote control's buttons |
| `SwipePager.java`, `PullToRefreshLayout.java` | Shared screen parts |

## Build

```bash
./build_apk.sh
```

It makes `fanime.apk`. The script looks for the Android SDK in `$ANDROID_HOME`, `/opt/android-sdk`
and `~/Library/Android/sdk`. It needs platform 34 and uses the newest build tools there. The signing key is a debug key in `~/.android/`, made on the
first build. Keep it: Android refuses an update signed with another key. APK files are not in git.
