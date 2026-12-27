# Curtain

A TV app for Android-based Fire TVs and Android TV. It plays films, series and live streams from sources its owner adds: a debrid account, addons, links and playlists. It comes with no sources and suggests none.

It is a modified version of [Nuvio Arc](https://github.com/ysosrs123/NuvioTV-Fork), itself a modified version of [NuvioTV](https://github.com/NuvioMedia/NuvioTV), and is not affiliated with either. See [NOTICE.md](NOTICE.md) for its origin and [their README](docs/nuvio-arc-readme.md) for what it was built from.

## Get it
- **[Download](https://github.com/o6ori/tv-streaming-app/releases)**: take the newest version. `app-full-armeabi-v7a-release.apk` fits every Fire TV that can run Curtain; `app-full-arm64-v8a-release.apk` is for 64-bit Android TV boxes and is untried.
- **[How to install and set it up](docs/setup-guide.md)**, with the remote only, no computer needed.
- It needs Fire OS 6 or later. Fire TVs with Vega OS cannot run it.
- Curtain looks for new versions here and asks before it installs one.

Found a problem? Open an [issue](https://github.com/o6ori/tv-streaming-app/issues) and say which TV you have. Leave out keys and links: anyone can read issues.

## What it does
- Home, Movies, Shows and Search with ratings, trailers and a row to continue watching.
- Profiles with a kids lock and rating limits, private viewing, and a backup that can be locked with a PIN.
- Moves to the next source by itself when one is dead or breaks off.
- Trakt, SIMKL and AniList, content warnings and a "For you" page.
- Watch parties: encrypted, over public Nostr relays, each viewer with their own sources.
- Sports from the owner's own links: live playback, two games at once, and games, scores and tables with a free Highlightly key.
- All keys and links are typed on a phone page that only answers in the home network, and are kept sealed on the TV.

## Building
Android SDK and JDK 21. `./gradlew :app:assembleFullRelease -ParcVersionCode=<n> -ParcVersionName=<name>`; signing and optional keys are read from `local.properties`, which is not in the repository. `-PnuvioAppIdSuffix=.name` builds a second copy that installs beside the first. Tests: `./gradlew :app:testFullDebugUnitTest`.

What is still open is in [docs/open-points.md](docs/open-points.md).

## Licence
[GNU General Public License v3.0](LICENSE). Anyone who receives the app may have this source code.
