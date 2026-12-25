# fanime for Android

The native Android app (named **FA** on the phone) of [fanime](../fanime-web), the anime server on the home network. Plain Java and Android
views, with no libraries and no Gradle. It runs on Android 7.0 (API 24) and later.

## What it does

- Shows your lists from the server and how full its disk is.
- Searches for anime, and adds it to or removes it from My List.
- Asks the server to download episodes, and shows the state of each one.
- Plays downloaded episodes, with speed control, previous and next episode, and skip times.
- Changes server settings, such as the speed limit and automatic downloads.

The server address starts as `http://192.168.0.42:3002`; change it in the app's settings. The phone must be on the home network, and
the connection is plain HTTP.

## Files

All code is in `src/id/febri/fanime/`.

| File | What it is |
|---|---|
| `ApiClient.java` | Calls to the server, and the default address |
| `MainActivity.java` | Lists and settings |
| `SearchActivity.java` | Search |
| `AnimeActivity.java` | One anime and its episodes |
| `PlayerActivity.java` | The video player |
| `SwipePager.java`, `PullToRefreshLayout.java` | Shared screen parts |

## Build

```bash
./build_apk.sh
```

It makes `fanime.apk`. The script expects the Android SDK in `/opt/android-sdk` (platform 34,
build tools 34.0.0), so change `SDK` at the top if it is elsewhere. The signing key is a debug key in `~/.android/`, made on the
first build. Keep it: Android refuses an update signed with another key. APK files are not in git.
