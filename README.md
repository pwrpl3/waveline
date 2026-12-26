# Waveline

Android music downloader + full-screen synced-lyrics player with an animated waveform.

* **Download**: type a song name or paste a link -> audio (m4a/AAC preferred) + title/artist/duration via **yt-dlp**. YouTube downloads get the official cover from iTunes or Deezer when the song clearly matches, otherwise the video thumbnail.
* **Lyrics**: [LRCLIB](https://lrclib.net) synced `.lrc` first, plain lyrics as fallback, cached on disk, "no lyrics" state with retry.
* **Player**: Media3/ExoPlayer in a foreground service (lock-screen + notification controls), shuffle / repeat / queue.
* **Layout**: two columns on tablets and landscape (width >= 640 dp), single column on portrait phones.
* **Music app shell**: Home / Search / Your Library tabs, a persistent player bar, playlists, Liked Songs, artist and album pages,
  a queue with automatic "similar songs" (see below). Tap the player bar to open the full-screen Now Playing view.

## Using the app

| Where | What you can do |
|---|---|
| **Home** | Quick access to Liked Songs and your playlists; shelves for Recently played, *More like "last song"*, Your artists, Recently added, Your playlists. **+** downloads music. |
| **Search** | Searches your downloaded songs, artists, albums, playlists, and genre/mood labels (accent- and case-insensitive; every word must match). Filter by All / Songs / Artists / Albums / Playlists. Empty field: recent searches and browse tiles (your most common genres/moods). Every result list ends with *Download "..." from the web*. |
| **Your Library** | Playlists, Liked Songs, Artists, Albums and Songs, sortable by Recents or A-Z. **+** creates a playlist or downloads music. |
| **Playlists** | Create (from the Library tab or "Add to playlist" -> New playlist), rename + description, delete, add songs (multi-select picker), remove, reorder (Move up / Move down in a song's menu). A song can be in many playlists. |
| **Songs** | The three-dot menu on any song: Play next, Add to queue, Like, Add to playlist, Go to artist / album, Save to Music folder, Remove from library. |
| **Player bar / Now Playing** | Play/pause, like, progress line; in the full view: previous/next, seek on the waveform, shuffle, repeat (off / all / one), like, add to playlist, queue, synced lyrics. |
| **Queue** | *Next in queue* (what you added), *Next up* (playlist/album you started), *Autoplay* (similar songs). Tap to jump, menu to move to next or remove, **Clear queue**. |

## Automatic queue (similar songs)

Whenever you start a song, Waveline fills the upcoming queue with ~20 similar songs from your library. When the queue
runs out (and repeat is off) it appends 12 more, so music keeps going. Starting a playlist / album / artist / Liked Songs
queues that list first and puts the similar songs after it.

* **Similarity** = genre (40%), mood (25%), style (15%), same artist (12%), same album (5%), re-weighted to the signals the
  current song actually has. Songs you liked rank slightly higher, songs you play a lot slightly higher still, songs you
  played very recently slightly lower. No more than two songs by one artist in a row; ties are broken randomly so it isn't
  the same list every time.
* **Where genre / mood / style come from**: new downloads store yt-dlp's genre and tags; mood and style are also inferred from
  keywords in the title, album and tags (e.g. "chill", "lofi", "acoustic", "remix", "live"). Songs downloaded with older
  versions only have title/album keywords to go on, so their matches are weaker until they are downloaded again.
* **Search history is excluded.** Songs that are in your search history are never added to the automatic queue (nor to the
  "More like ..." shelf). "In your search history" means: you opened the song from search results, or its title (or
  "artist title") is exactly what you searched for. The last 30 searches are kept. Remove an entry (x) or *Clear all* on the
  Search tab and the song becomes eligible again. Songs you explicitly queue with *Play next* / *Add to queue* are always
  allowed. Queries typed into the download sheet are not part of this history.
* Shuffle only reorders what is coming up: your own queue stays on top, and turning shuffle off restores the original order.

## YouTube search and listening

* **Search tab -> YouTube**: results show title, channel, thumbnail and length. Tap to listen without saving (the audio goes to a temporary file, which takes a few seconds first); the menu has *Play next*,
  *Add to queue* and *Download to library*.
* **Add music**: type a song name and tap the matches you want, or paste a link to download it directly.
* **Download queue**: one song at a time, with progress, cancel and retry per song. Playlist imports go through the same
  queue. Downloads stop when the app is closed; the queue itself is not saved.
* **Playlist import** (*Your Library -> + -> Import playlist*): paste a public **Spotify**, **Apple Music**, **Deezer**, or **YouTube** playlist/album link (or a plain text list of `Artist - Title` lines). Waveline reads the public track list metadata and matches each song on YouTube via `yt-dlp` — no streaming account login or DRM decryption is used.
* **Settings** (gear icon on Home / Your Library): live language switcher (**System default**, **English**, **Türkçe**), accent color swatches, **Matte Dark / Pure Black (AMOLED)** theme, font selector (**SF Pro Display Bold / System default**), lyrics alignment, cover-art ambient player backdrop, waveform animation toggle, `yt-dlp` version/update & audio quality presets (**Opus `-f ba`** default), autoplay toggle, cache clearing, and backup export/import.
* **Lyrics menu** (player): `-` / `+` move the lyrics in 25 ms steps (positive = later), *Choose lyrics* lists the LRCLIB
  matches, *Reload lyrics* fetches again. Long-press a synced line as it is sung to set the delay from it. Each song keeps
  its own delay and lyrics choice.
* **Gestures**: swipe the player bar left / right for next / previous, swipe down on the player header to close it.
* **Sleep timer** (moon, top of the player): 15, 30, 45 or 60 minutes, or the end of the song.
* **Edit details** (a song's menu): title, artist, album and cover. Likes, playlists and history stay with the song.
* **Reorder**: drag the handle in the queue or in a playlist. Dragging a queued song into another group moves it there.
* **Closing the app**: minimising or turning the screen off keeps playing; swiping it out of Recents stops playback.
  The queue, song, position and shuffle are saved, and come back paused at the next launch.
* **Backup**: Your Library -> the three dots -> *Export backup* / *Import backup*. One zip with songs, covers, playlists,
  likes, history, lyrics delays and cached lyrics. Importing adds what is missing; where both sides have something, the
  phone's version stays. Songs you deleted after making the backup come back.

## Architecture (and why)

**Kotlin + Jetpack Compose + Chaquopy (embedded CPython running yt-dlp)** instead of Kivy/Buildozer:

| Concern | Choice | Why it avoids conflicts |
|---|---|---|
| UI / animation | Native Compose `Canvas` + `LazyColumn` | 60 fps waveform and lyric scrolling without a Python render loop |
| Playback | Media3 `ExoPlayer` inside a `MediaSessionService` | Exactly one audio owner; audio focus, noisy-output, notification and lock screen are handled by the platform library, never by Python |
| Downloading | yt-dlp (pure Python wheel) via Chaquopy, called only on `Dispatchers.IO` | Python never touches the player or the UI thread; cancel flag + socket timeouts + 10-minute watchdog |
| FFmpeg | **Not used** | We request a single audio-only stream (`bestaudio[ext=m4a]/...`), so no merge/transcode is needed; no post-processors, no fixup step |
| Waveform | `MediaExtractor` + `MediaCodec` decode -> 256-bucket RMS envelope, cached | No native audio libraries to bundle |
| Lyrics | `HttpURLConnection` -> LRCLIB, duration-matched, cached JSON | No extra dependencies |
| Build | Gradle wrapper + Chaquopy `pip { install("yt-dlp") }` | Every CI build bundles the newest yt-dlp; an in-app "Update yt-dlp" button hot-swaps a newer wheel from PyPI (SHA-256 verified) |

Buildozer was rejected because p4a builds are slow/fragile in CI, FFmpeg + SDL2 audio + yt-dlp is the exact conflict zone,
and Kivy cannot match native text/scroll/animation quality.

## Font (SF Pro Display Bold)

Waveline uses **SF Pro Display Bold** as its main typeface when a copy of the font is present. Every text weight in the app is then drawn in that one
bold face. Without a font file the app falls back to the system font, so nothing breaks.

**Waveline does not include the font.** SF Pro is Apple's, and Apple's licence only allows it for interface mockups for Apple platforms; it may not be
bundled in an Android app or redistributed. If you add your own copy for a private build, keep it out of any public repository, public release or shared
APK. A free lookalike with an open licence is **Inter** (Inter-Bold.ttf, SIL OFL), which is picked up the same way.

How to add it:

* **GitHub Actions:** put `SF-Pro-Display-Bold.otf` (or `Inter-Bold.ttf`) anywhere in the repository, for example next to `Waveline.zip`. The workflow
  finds it and copies it into the app before building. Make the repository **private** if the file is SF.
* **Local build:** copy the file into `app/src/main/assets/fonts/`.

Accepted names (case, spaces, `-` and `_` are ignored): `SF-Pro-Display-Bold.otf` / `.ttf`, `Inter-Bold.ttf` / `.otf`. SF is preferred when both are present.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | yt-dlp, LRCLIB, cover art, yt-dlp updates |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK` | background playback service |
| `POST_NOTIFICATIONS` (runtime, Android 13+) | media notification / lock-screen controls. Requested at first launch; playback works if denied |

No storage permission: downloads live in app storage; "Save to Music folder" uses MediaStore (scoped storage).

## Get the APK from GitHub (first push)

1. Create an empty GitHub repository and push this folder to `main`:
   ```bash
   git init && git add . && git commit -m "Waveline"
   git branch -M main
   git remote add origin https://github.com/<you>/<repo>.git
   git push -u origin main
   ```
2. Open the repo -> **Actions** -> the **Build and release APK** run (about 8-15 minutes the first time).
3. When it is green, open the run and download **Waveline-apk** under *Artifacts* (a zip containing `Waveline-<sha>.apk`).
4. Unzip, copy the APK to your phone, allow "install unknown apps", install.

### Releasing

The workflow (`.github/workflows/build-apk.yml`) runs the Python and Kotlin tests, builds the APK and, for a release, publishes it:

* **Push a tag**: `git tag v1.2.0 && git push origin v1.2.0` -> a GitHub Release "Waveline 1.2.0" with `Waveline-1.2.0.apk` and a
  `.sha256` checksum attached and auto-generated release notes. A tag with a suffix (`v1.2.0-rc1`) is marked as a pre-release.
* **Or from the web**: Actions -> *Build and release APK* -> *Run workflow* -> type a version (e.g. `1.2.0`). The tag is created for you.
  Leave the version empty for a plain build.
* Pushes to `main` and pull requests only build; the APK is under the run's *Artifacts*.

The tag becomes the app's `versionName`; `versionCode` is the workflow run number, so each build can be installed over the previous one.

**Your own signing key (optional, recommended before sharing the APK).** Without it, builds are signed with the committed throw-away key.
```bash
keytool -genkeypair -v -keystore release.jks -alias waveline -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 release.jks        # macOS: base64 -i release.jks
```
Add these under Settings -> Secrets and variables -> Actions: `WAVELINE_KEYSTORE_B64` (the base64 text), `WAVELINE_STORE_PASSWORD`,
`WAVELINE_KEY_ALIAS` (`waveline`), `WAVELINE_KEY_PASSWORD`. Keep `release.jks` backed up: if the key changes, phones that have the
app installed must uninstall it before the new APK can be installed.

### Uploading the project as a zip
If you upload `Waveline.zip` to the repository as it is (plus the workflow file at `.github/workflows/build-apk.yml`), the workflow unpacks the zip on the
runner and builds from there, so it works without git knowledge. Tags and releases work the same way. Pushing the extracted files is still the better setup:
you can browse and edit the code on GitHub, and a build does not depend on a zip.

### Notes
* The APK is signed with the committed throw-away key `app/waveline-dev.jks`, so every build can update the previous one in place.
  Use your own key before publishing: set `WAVELINE_KEYSTORE`, `WAVELINE_STORE_PASSWORD`, `WAVELINE_KEY_ALIAS`, `WAVELINE_KEY_PASSWORD`.
* ABIs: `arm64-v8a` and `x86_64` (Chaquopy dropped 32-bit ABIs for Python 3.12+). Min Android 10 (API 29).

## Build locally

Requirements: JDK 17, Android SDK (API 36), **Python 3.13 on PATH** (Chaquopy needs the same minor version as the app).

```bash
./gradlew :app:assembleRelease     # -> app/build/outputs/apk/release/app-release.apk
python -m pip install pytest yt-dlp && python -m pytest tests -q          # Python tests
YTDL_INTEGRATION=1 python -m pytest tests -q                              # + real yt-dlp download test
./gradlew :app:testReleaseUnitTest # Kotlin tests (LRC parser, recommender, search, queue planner, playlists, navigation)
```

## Known limitations (read this)

* **YouTube changes constantly.** yt-dlp now wants a JavaScript runtime (Deno/Node) for many YouTube formats, which Android cannot provide.
  Waveline asks YouTube for the `android_vr` client first (works without JS for most videos) and falls back to yt-dlp defaults.
  If YouTube stops working: tap **Update yt-dlp** in the add-music sheet, or rebuild. SoundCloud, Bandcamp and direct links are far more stable.
* Download only content you have the right to download; check the terms of the sites you use.
* A search query downloads the top YouTube result. For a specific version, paste its link.
* Waveform for formats the device cannot decode falls back to an animated placeholder (playback still works).
* Artists and albums are derived from the song details (artist = the first name in "A, B & C"). *Edit details* corrects
  Waveline's copy, not the tags inside the audio file.
* Songs you listen to without downloading need a connection the first time, and can't be liked or added to Waveline playlists. Download a
  song to keep it.

## Repository layout

```
.github/workflows/build-apk.yml      CI: tests, build, upload artifact / release
app/build.gradle.kts                 Android + Chaquopy (yt-dlp) + Compose + Media3 + Reorderable
app/src/main/python/ytdl_bridge.py   yt-dlp wrapper (download, metadata cleanup, cancel, self-update)
app/src/main/java/com/plauto/waveline/
  MainActivity.kt, WavelineApp.kt, PlaybackService.kt
  data/   Downloader, LyricsRepository, LrcParser, WaveformExtractor, LibraryStore, MediaExporter, Models, AppPaths
          UserData + UserDataStore (playlists, likes, search history, plays, lyrics delay per song -> userdata.json)
          TrackTraits, Recommender (genre/mood/style similarity), QueuePlanner (queue + shuffle rules)
          LibraryIndex (artists, albums), SearchEngine, TextFold, FontChoice
  ui/     PlayerViewModel, MainScreen (tabs, sheets, overlay), Navigation (per-tab back stacks), Components
          HomeScreen, SearchScreen, LibraryScreen, CollectionScreens (playlist / liked / album / artist), PlaylistSheets
          NowPlayingScreen, PlayerMenus, LyricsPicker, EditSongDialog, WaveformView, LyricsView, Sheets (queue, downloads)
tests/                               pytest for the Python bridge
app/src/test/                        JUnit tests for the pure-Kotlin logic (no Android classes needed)
```
