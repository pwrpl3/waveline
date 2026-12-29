"""yt-dlp bridge for Waveline.

Everything the Kotlin side needs from yt-dlp goes through this one module, and every public
function returns a JSON string, so no Python objects ever cross the language boundary.

Design choices that avoid the usual Android conflicts:

* No FFmpeg. We only ever ask for a single audio-only stream (m4a/AAC preferred), so no
  merging, remuxing or transcoding is needed; Media3 plays m4a/opus natively.
* No post-processors and no "fixup" step (both would look for ffmpeg and print warnings).
* No yt-dlp cache directory (HOME is not reliably writable on Android).
* Every network call has a socket timeout, and the progress hook polls a cancel flag so the
  UI (or a watchdog timer) can abort a running download.
* yt-dlp can be updated at run time from PyPI, without rebuilding the app.
"""

import hashlib
import json
import os
import re
import shutil
import sys
import threading
import time
import urllib.parse
import urllib.request
import zipfile

import cover_art

_cancel = threading.Event()
_lock = threading.Lock()
_yt = None  # the imported yt_dlp module
_update_root = None

SOCKET_TIMEOUT = 20
UA = "Waveline/1.0 (+https://github.com)"

# Best audio-only stream (Opus preferred when available), falling back to best muxed format
# if a video/client does not expose an audio-only stream. Media3 plays opus/m4a/mp4 natively.
AUDIO_FORMAT = "ba/b"

# android_vr does not need a JavaScript runtime or a PO token for most videos, which matters
# because Android cannot run Deno/Node. Each fallback client is tried separately so a transient
# DRM/SABR error on one client (e.g. tv) does not stop yt-dlp from trying the others.
YOUTUBE_CLIENT_ATTEMPTS = [
    {"youtube": {"player_client": ["android_vr"]}},
    {"youtube": {"player_client": ["ios"]}},
    {"youtube": {"player_client": ["android"]}},
    {"youtube": {"player_client": ["tv"]}},
    {"youtube": {"player_client": ["mweb"]}},
    None,  # yt-dlp's default clients
]
# Another client cannot change these outcomes, so don't waste time retrying.
_FINAL_CODES = {"private", "members", "invalid", "network"}


class Cancelled(Exception):
    """Raised from inside the progress hook when the user (or watchdog) cancels."""


# --------------------------------------------------------------------------------------------
# Import / update management
# --------------------------------------------------------------------------------------------

def _version_key(name):
    parts = re.findall(r"\d+", name)
    return tuple(int(p) for p in parts)


def _newest_update_dir(root):
    if not root or not os.path.isdir(root):
        return None
    candidates = []
    for name in os.listdir(root):
        path = os.path.join(root, name)
        if os.path.isfile(os.path.join(path, "yt_dlp", "__init__.py")):
            candidates.append((_version_key(name), path))
    if not candidates:
        return None
    candidates.sort()
    return candidates[-1][1]


def _purge_modules():
    for name in [m for m in sys.modules if m == "yt_dlp" or m.startswith("yt_dlp.")]:
        del sys.modules[name]


def _import_ytdlp():
    """Import yt_dlp, preferring a downloaded update over the version bundled in the APK."""
    global _yt
    with _lock:
        if _yt is not None:
            return _yt
        update_dir = _newest_update_dir(_update_root)
        if update_dir:
            sys.path.insert(0, update_dir)
            try:
                import yt_dlp  # noqa: F401
                _yt = sys.modules["yt_dlp"]
                return _yt
            except Exception:
                # A broken update must never brick the app: drop it and use the bundled copy.
                try:
                    sys.path.remove(update_dir)
                except ValueError:
                    pass
                _purge_modules()
                shutil.rmtree(update_dir, ignore_errors=True)
        import yt_dlp  # noqa: F401
        _yt = sys.modules["yt_dlp"]
        return _yt


def _current_version():
    try:
        yt = _import_ytdlp()
        return str(yt.version.__version__)
    except Exception:
        try:
            from yt_dlp.version import __version__
            return str(__version__)
        except Exception:
            return "unknown"


def init(update_root):
    """Called once from Kotlin at start-up (on a worker thread). Returns the yt-dlp version."""
    global _update_root
    _update_root = update_root
    os.makedirs(update_root, exist_ok=True)
    return json.dumps({"ok": True, "version": _current_version()})


def version():
    return _current_version()


def cancel():
    _cancel.set()


def _asked_to_stop(listener):
    """Whether this one download was cancelled. Listeners without the method never are."""
    check = getattr(listener, "isCancelled", None)
    return bool(check and check())


def _http_get(url, timeout=SOCKET_TIMEOUT):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    return urllib.request.urlopen(req, timeout=timeout)


def _safe_extract(zf, prefix, dest):
    """Extract only members under `prefix`, refusing paths that escape `dest` (zip-slip)."""
    dest_real = os.path.realpath(dest)
    count = 0
    for info in zf.infolist():
        if not info.filename.startswith(prefix) or info.filename.endswith("/"):
            continue
        target = os.path.realpath(os.path.join(dest, info.filename))
        if not target.startswith(dest_real + os.sep):
            raise ValueError("unsafe path in archive: " + info.filename)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with zf.open(info) as src, open(target, "wb") as out:
            shutil.copyfileobj(src, out)
        count += 1
    return count


def update():
    """Download the newest yt-dlp wheel from PyPI, verify its SHA-256, unpack it, and hot-swap."""
    global _yt
    try:
        if not _update_root:
            return json.dumps({"ok": False, "error": "Updater is not initialised."})
        with _http_get("https://pypi.org/pypi/yt-dlp/json") as resp:
            meta = json.loads(resp.read().decode("utf-8"))
        latest = meta["info"]["version"]
        current = _current_version()
        if _version_key(latest) <= _version_key(current):
            return json.dumps({"ok": True, "updated": False, "version": current,
                               "message": "yt-dlp %s is already the newest version." % current})

        wheel = None
        for item in meta["urls"]:
            if item.get("packagetype") == "bdist_wheel" and item["filename"].endswith("py3-none-any.whl"):
                wheel = item
                break
        if wheel is None:
            return json.dumps({"ok": False, "error": "No universal wheel found on PyPI."})

        tmp = os.path.join(_update_root, "download.whl.part")
        digest = hashlib.sha256()
        with _http_get(wheel["url"], timeout=30) as resp, open(tmp, "wb") as out:
            while True:
                chunk = resp.read(64 * 1024)
                if not chunk:
                    break
                digest.update(chunk)
                out.write(chunk)
        if digest.hexdigest() != wheel["digests"]["sha256"]:
            os.remove(tmp)
            return json.dumps({"ok": False, "error": "Checksum mismatch - update discarded."})

        target = os.path.join(_update_root, latest)
        shutil.rmtree(target, ignore_errors=True)
        os.makedirs(target, exist_ok=True)
        with zipfile.ZipFile(tmp) as zf:
            n = _safe_extract(zf, "yt_dlp/", target)
        os.remove(tmp)
        if n == 0:
            shutil.rmtree(target, ignore_errors=True)
            return json.dumps({"ok": False, "error": "Update archive was empty."})

        # Hot-swap: forget the old modules, put the new copy first on sys.path, re-import.
        with _lock:
            old_yt = _yt
            old_path = list(sys.path)
            _yt = None
            _purge_modules()
            sys.path.insert(0, target)
        try:
            new_yt = _import_ytdlp()
            new_version = str(new_yt.version.__version__)
        except Exception as exc:  # roll back
            with _lock:
                sys.path[:] = old_path
                _purge_modules()
                shutil.rmtree(target, ignore_errors=True)
                _yt = old_yt
            return json.dumps({"ok": False, "error": "New version failed to load: %s" % exc})

        for name in os.listdir(_update_root):  # keep only the newest unpacked copy
            path = os.path.join(_update_root, name)
            if os.path.isdir(path) and path != target:
                shutil.rmtree(path, ignore_errors=True)
        return json.dumps({"ok": True, "updated": True, "version": new_version,
                           "message": "Updated to yt-dlp %s." % new_version})
    except Exception as exc:
        return json.dumps({"ok": False, "error": _short_error(exc)})


# --------------------------------------------------------------------------------------------
# Metadata normalisation (pure functions - unit tested in tests/test_ytdl_bridge.py)
# --------------------------------------------------------------------------------------------

_NOISE = re.compile(
    r"[\(\[\{]\s*(?:official\s*)?(?:music\s*)?(?:video|audio|lyrics?(?:\s*video)?|visuali[sz]er|"
    r"hd|hq|4k|remaster(?:ed)?(?:\s*\d{4})?|explicit|clean|full\s*(?:song|album)|"
    r"live(?:\s*(?:at|from|in)[^\)\]\}]*)?|m/?v|audio\s*only)\s*[\)\]\}]",
    re.IGNORECASE,
)
_FEAT_TAIL = re.compile(r"\s*[\(\[]?\s*(?:feat\.?|ft\.?|featuring)\s+[^\)\]]*[\)\]]?\s*$", re.IGNORECASE)
_SEPARATORS = (" - ", " – ", " — ", " | ", " : ")


def _clean_text(value):
    value = _NOISE.sub("", value or "")
    value = re.sub(r"\s{2,}", " ", value).strip(" -–—|:·")
    return value.strip()


def _clean_artist(name):
    name = (name or "").strip()
    name = re.sub(r"\s*-\s*Topic$", "", name, flags=re.IGNORECASE)
    if len(name) > 4:
        name = re.sub(r"\s*vevo$", "", name, flags=re.IGNORECASE)
    return name.strip()


def _first_artist(artist):
    """LRCLIB matches best on the primary artist; 'A, B & C' -> 'A'."""
    parts = re.split(r"\s*(?:,|&|;|\bfeat\.?(?=\s)|\bft\.?(?=\s))\s*", artist, maxsplit=1, flags=re.IGNORECASE)
    return parts[0].strip() or artist


def normalise_metadata(info):
    """Turn a yt-dlp info dict into clean {title, artist, album} suitable for a lyrics lookup."""
    title = (info.get("track") or "").strip()
    artist = (info.get("artist") or "").strip()
    if not artist and info.get("artists"):
        artist = ", ".join(str(a) for a in info["artists"] if a)
    if not artist:
        artist = (info.get("creator") or "").strip()
    album = (info.get("album") or "").strip()
    raw_title = (info.get("title") or "").strip()

    if not title:
        title = _clean_text(raw_title)
        # "Artist - Title" is the dominant convention on YouTube/SoundCloud uploads.
        if not artist:
            for sep in _SEPARATORS:
                if sep in title:
                    left, right = title.split(sep, 1)
                    if left.strip() and right.strip():
                        artist, title = left.strip(), right.strip()
                        break
        else:
            lowered = title.lower()
            for sep in _SEPARATORS:
                prefix = (artist + sep).lower()
                if lowered.startswith(prefix):
                    title = title[len(prefix):].strip()
                    break
    if not artist:
        artist = (info.get("uploader") or info.get("channel") or "").strip()

    artist = _clean_artist(artist)
    title = _clean_text(title) or raw_title or "Unknown title"
    title = _FEAT_TAIL.sub("", title).strip() or title
    if not artist:
        artist = "Unknown artist"
    return {"title": title, "artist": artist, "album": album, "lookup_artist": _first_artist(artist)}


_GENERIC_CATEGORIES = {"music", "entertainment", "people & blogs", "film & animation"}
_MAX_TAGS = 25
_MAX_TAG_LEN = 40


def _clean_labels(values, limit):
    """Trim, drop URLs/blank/over-long entries, de-duplicate case-insensitively, keep order."""
    seen = set()
    out = []
    for value in values:
        text = re.sub(r"\s+", " ", str(value or "")).strip().strip("#").strip()
        if not text or len(text) > _MAX_TAG_LEN or re.match(r"^https?://", text, re.IGNORECASE):
            continue
        key = text.lower()
        if key in seen:
            continue
        seen.add(key)
        out.append(text)
        if len(out) >= limit:
            break
    return out


def extract_tags(info):
    """Pull genre-like metadata out of a yt-dlp info dict.

    Returns {"genres": [...], "tags": [...]}. `genres` come from the structured genre fields
    ("Hip-Hop/Rap" is split into two); `tags` are the uploader's tags plus non-generic
    categories. The app uses both to find similar songs for the auto-built queue.
    """
    raw_genres = []
    for source in (info.get("genre"), info.get("genres")):
        if isinstance(source, str):
            raw_genres.append(source)
        elif isinstance(source, (list, tuple)):
            raw_genres.extend(str(g) for g in source if g)
    genres = []
    for entry in raw_genres:
        genres.extend(part for part in re.split(r"\s*[,;/]\s*", entry) if part)

    raw_tags = []
    for source in (info.get("tags"), info.get("categories")):
        if isinstance(source, (list, tuple)):
            raw_tags.extend(str(t) for t in source if t)
    raw_tags = [t for t in raw_tags if t.strip().lower() not in _GENERIC_CATEGORIES]

    return {"genres": _clean_labels(genres, 5), "tags": _clean_labels(raw_tags, _MAX_TAGS)}


# --------------------------------------------------------------------------------------------
# Links (pure functions - unit tested)
# --------------------------------------------------------------------------------------------

_VIDEO_ID = re.compile(r"^[0-9A-Za-z_-]{11}$")
_LIST_ID = re.compile(r"^[0-9A-Za-z_-]{2,128}$")
_BARE_LINK = re.compile(
    r"^(?:(?:www|m|music)\.)?(?:youtube\.com|youtube-nocookie\.com|youtu\.be|soundcloud\.com)/\S+",
    re.IGNORECASE,
)
_WRAPPERS = "<>()[]{}\"'\u201c\u201d\u2018\u2019"


NO_PLAYLISTS = "For playlists, use Your Library, then +, then Import playlist."


class InvalidLink(ValueError):
    """A YouTube link that points at nothing playable. The message is shown to the user."""


def extract_url(text):
    """The first link in pasted or shared text (scheme added if missing), or None."""
    for token in (text or "").split():
        token = token.strip(_WRAPPERS + ",")
        match = re.search(r"https?://[^\s<>\"']+", token, re.IGNORECASE)
        if match:
            return match.group(0).rstrip(".,;!?)]}")
        if _BARE_LINK.match(token):
            return "https://" + token.rstrip(".,;!?")
    return None


def parse_youtube(url):
    """{"video_id", "playlist_id"} (either may be None) for a YouTube link, else None."""
    try:
        parts = urllib.parse.urlsplit(url)
        host = (parts.hostname or "").lower()
    except ValueError:
        return None
    for prefix in ("www.", "m.", "music."):
        if host.startswith(prefix):
            host = host[len(prefix):]
            break
    if host not in ("youtube.com", "youtu.be", "youtube-nocookie.com"):
        return None

    query = urllib.parse.parse_qs(parts.query)
    segments = [seg for seg in parts.path.split("/") if seg]
    video = None
    if host == "youtu.be":
        video = segments[0] if segments else None
    elif segments and segments[0] == "watch":
        video = (query.get("v") or [None])[0]
    elif len(segments) >= 2 and segments[0] in ("shorts", "live", "embed", "v"):
        video = segments[1]
    if video == "videoseries" or not (video and _VIDEO_ID.match(video)):
        video = None
    playlist = (query.get("list") or [None])[0]
    if not (playlist and _LIST_ID.match(playlist)):
        playlist = None
    return {"video_id": video, "playlist_id": playlist}


def video_url(video_id):
    return "https://www.youtube.com/watch?v=" + video_id


def resolve_input(query):
    """Classify what the user typed as ("search" | "video" | "playlist" | "url", target)."""
    text = (query or "").strip()
    url = extract_url(text)
    if url is None:
        return "search", text
    yt = parse_youtube(url)
    if yt is None:
        return "url", url
    if yt["video_id"]:
        # Extra parameters (list=, si=, t=, index=...) are dropped on purpose.
        return "video", video_url(yt["video_id"])
    if yt["playlist_id"]:
        return "playlist", url
    raise InvalidLink("That YouTube link doesn't point to a video or playlist. Check it and paste it again.")


def build_target(query):
    """What to hand to yt-dlp: a cleaned-up URL, or a one-result YouTube search."""
    kind, target = resolve_input(query)
    return "ytsearch1:" + target if kind == "search" else target


# --------------------------------------------------------------------------------------------
# Errors
# --------------------------------------------------------------------------------------------

# Checked in order; the first rule with a matching fragment wins.
_ERROR_RULES = (
    ("private", ("private video", "video is private", "playlist is private"),
     "This video is private, so it can't be played."),
    ("age", ("age-restricted", "confirm your age", "inappropriate for some users"),
     "This video is age-restricted and needs a signed-in account."),
    ("sign_in", ("sign in to confirm you", "not a bot"),
     "YouTube asked for a sign-in check. Try 'Update yt-dlp', or use another source."),
    ("members", ("members-only", "join this channel", "channel's members"),
     "This video is for channel members only."),
    ("geo", ("not available in your country", "geo restrict", "geo-restrict", "in your country"),
     "This video isn't available in your country."),
    ("live", ("live event will begin", "premieres in", "live stream recording is not available"),
     "This stream or premiere isn't available yet."),
    ("drm", ("drm protected", "drm-protected", "is drm"),
     "YouTube temporarily flagged this stream as DRM protected. Try 'Update yt-dlp' or retry."),
    ("forbidden", ("http error 403",),
     "The server refused the request (HTTP 403). Try 'Update yt-dlp' and retry."),
    ("unavailable", ("video unavailable", "video is unavailable", "video is not available", "has been removed",
                     "does not exist", "has been terminated", "http error 404"),
     "That video or playlist is unavailable (removed, blocked or never existed)."),
    ("invalid", ("is not a valid url", "unsupported url", "incomplete youtube id"),
     "That link isn't valid. Check it and paste it again."),
    ("network", ("urlopen error", "timed out", "unable to download", "name resolution", "getaddrinfo",
                 "connection reset", "network is unreachable"),
     "Network problem while contacting the server. Check your connection and retry."),
)


def classify_error(exc):
    """(code, message for the user)."""
    text = str(exc) or exc.__class__.__name__
    text = re.sub(r"\x1b\[[0-9;]*m", "", text)  # strip ANSI colours yt-dlp may add
    text = re.sub(r"^ERROR:\s*", "", text).strip()
    if isinstance(exc, InvalidLink):
        return "invalid", text
    low = text.lower().replace("\u2019", "'")
    for code, fragments, message in _ERROR_RULES:
        if any(fragment in low for fragment in fragments):
            return code, message
    return "other", text[:300]


def _short_error(exc):
    return classify_error(exc)[1]


def _failure(exc):
    code, message = classify_error(exc)
    return json.dumps({"ok": False, "code": code, "error": message})


def _with_clients(attempt):
    """Run `attempt(extractor_args)` with each YouTube client until one works."""
    errors = []
    saw_drm = False
    for extractor_args in YOUTUBE_CLIENT_ATTEMPTS:
        try:
            return attempt(extractor_args)
        except Exception as exc:  # noqa: BLE001
            errors.append(exc)
            code = classify_error(exc)[0]
            if code == "drm":
                saw_drm = True
            if code in _FINAL_CODES:
                break
    # YouTube occasionally serves a false-positive DRM manifest on the first session hit;
    # one fresh retry with android_vr after a brief pause usually succeeds.
    if saw_drm and not any(classify_error(e)[0] in _FINAL_CODES for e in errors):
        time.sleep(0.8)
        try:
            return attempt(YOUTUBE_CLIENT_ATTEMPTS[0])
        except Exception as exc:  # noqa: BLE001
            errors.append(exc)
    raise _most_useful(errors)


def _most_useful(errors):
    for exc in errors:
        if classify_error(exc)[0] in ("private", "members", "age", "geo", "live"):
            return exc
    return errors[-1]


# --------------------------------------------------------------------------------------------
# Search and listening
# --------------------------------------------------------------------------------------------

def _query_opts(extra=None, extractor_args=None):
    opts = {
        "quiet": True,
        "no_warnings": True,
        "skip_download": True,
        "socket_timeout": SOCKET_TIMEOUT,
        "retries": 2,
        "extractor_retries": 1,
        "cachedir": False,
        "ignoreerrors": False,
    }
    if extra:
        opts.update(extra)
    if extractor_args:
        opts["extractor_args"] = extractor_args
    return opts


def online_entry(entry):
    """A (flat) yt-dlp entry as the dict the app shows, or None if it can't be played."""
    if not entry:
        return None
    video_id = str(entry.get("id") or "")
    title = str(entry.get("title") or "").strip()
    if not _VIDEO_ID.match(video_id) or title in ("", "[Private video]", "[Deleted video]"):
        return None
    channel = str(entry.get("channel") or entry.get("uploader") or "").strip()
    duration = entry.get("duration")
    meta = normalise_metadata({"title": title, "uploader": channel})
    return {
        "video_id": video_id,
        "title": title,
        "channel": _clean_artist(channel) or "Unknown artist",
        "song": meta["title"],
        "artist": meta["artist"],
        "lookup_artist": meta["lookup_artist"],
        "duration": float(duration) if duration else 0.0,
        "thumbnail": "https://i.ytimg.com/vi/%s/mqdefault.jpg" % video_id,
    }


def online_entries(raw):
    seen = set()
    out = []
    for item in raw or []:
        entry = online_entry(item)
        if entry and entry["video_id"] not in seen:
            seen.add(entry["video_id"])
            out.append(entry)
    return out


_YTMUSIC_SEARCH_URL = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
# Protobuf filter for "Songs" tab on YouTube Music (excludes vlogs, news, Shorts, podcasts).
_YTMUSIC_SONGS_PARAMS = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"
_DURATION_RE = re.compile(r"^(?:(\d+):)?(\d{1,2}):(\d{2})$")
_PLAYS_RE = re.compile(r"^\d[\d.,]*\s*[KMBkmb]?\s+plays?$", re.I)


def _parse_duration_text(text):
    m = _DURATION_RE.match((text or "").strip())
    if not m:
        return 0.0
    hours = int(m.group(1) or 0)
    minutes = int(m.group(2))
    seconds = int(m.group(3))
    return float(hours * 3600 + minutes * 60 + seconds)


def _ytmusic_video_id(item):
    vid = (item.get("playlistItemData") or {}).get("videoId")
    if vid and _VIDEO_ID.match(str(vid)):
        return str(vid)
    overlay = (item.get("overlay") or {}).get("musicItemThumbnailOverlayRenderer") or {}
    btn = (overlay.get("content") or {}).get("musicPlayButtonRenderer") or {}
    vid = ((btn.get("playNavigationEndpoint") or {}).get("watchEndpoint") or {}).get("videoId")
    if vid and _VIDEO_ID.match(str(vid)):
        return str(vid)
    for col in item.get("flexColumns") or []:
        runs = ((col.get("musicResponsiveListItemFlexColumnRenderer") or {}).get("text") or {}).get("runs") or []
        for run in runs:
            vid = ((run.get("navigationEndpoint") or {}).get("watchEndpoint") or {}).get("videoId")
            if vid and _VIDEO_ID.match(str(vid)):
                return str(vid)
    return ""


def parse_ytmusic_search(data, limit=20):
    """Parse YouTube Music Innertube search JSON into Waveline online song entries."""
    tabs = (((data or {}).get("contents") or {}).get("tabbedSearchResultsRenderer") or {}).get("tabs") or []
    sections = []
    for tab in tabs:
        content = ((tab.get("tabRenderer") or {}).get("content") or {}).get("sectionListRenderer") or {}
        sections.extend(content.get("contents") or [])

    seen = set()
    out = []
    for section in sections:
        shelf = section.get("musicShelfRenderer") or {}
        for row in shelf.get("contents") or []:
            item = row.get("musicResponsiveListItemRenderer") or {}
            video_id = _ytmusic_video_id(item)
            if not video_id or video_id in seen:
                continue

            cols = item.get("flexColumns") or []
            title_runs = (((cols[0].get("musicResponsiveListItemFlexColumnRenderer") or {}).get("text") or {}).get("runs") or []) if cols else []
            song_title = "".join(r.get("text") or "" for r in title_runs).strip()
            if not song_title:
                continue

            meta_runs = (((cols[1].get("musicResponsiveListItemFlexColumnRenderer") or {}).get("text") or {}).get("runs") or []) if len(cols) > 1 else []
            duration = 0.0
            artist_parts = []
            fallback_parts = []
            for run in meta_runs:
                txt = (run.get("text") or "").strip()
                if not txt or txt in ("\u2022", "&", ",", "Song", "Video"):
                    continue
                d = _parse_duration_text(txt)
                if d > 0:
                    duration = d
                    continue
                if _PLAYS_RE.match(txt):
                    continue
                browse = ((run.get("navigationEndpoint") or {}).get("browseEndpoint") or {})
                page_type = ((browse.get("browseEndpointContextSupportedConfigs") or {})
                             .get("browseEndpointContextMusicConfig") or {}).get("pageType") or ""
                if page_type == "MUSIC_PAGE_TYPE_ARTIST":
                    artist_parts.append(txt)
                elif page_type != "MUSIC_PAGE_TYPE_ALBUM":
                    fallback_parts.append(txt)

            raw_artist = ", ".join(artist_parts) if artist_parts else (fallback_parts[0] if fallback_parts else "")
            artist = _clean_artist(raw_artist) or "Unknown artist"

            thumbs = (((item.get("thumbnail") or {}).get("musicThumbnailRenderer") or {}).get("thumbnail") or {}).get("thumbnails") or []
            thumb_url = (thumbs[-1].get("url") if thumbs else "") or ("https://i.ytimg.com/vi/%s/mqdefault.jpg" % video_id)
            if thumb_url.startswith("//"):
                thumb_url = "https:" + thumb_url

            seen.add(video_id)
            out.append({
                "video_id": video_id,
                "title": song_title,
                "channel": artist,
                "song": song_title,
                "artist": artist,
                "lookup_artist": artist if artist != "Unknown artist" else "",
                "duration": duration,
                "thumbnail": thumb_url,
            })
            if len(out) >= int(limit):
                return out
    return out


def _search_ytmusic(query, limit=20):
    """Query YouTube Music's Songs-only search endpoint. Returns [] on any error so callers can fall back."""
    payload = json.dumps({
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": "1.20250101.01.00",
                "hl": "en",
                "gl": "US",
            }
        },
        "query": query,
        "params": _YTMUSIC_SONGS_PARAMS,
    }).encode("utf-8")
    req = urllib.request.Request(
        _YTMUSIC_SEARCH_URL,
        data=payload,
        headers={
            "Content-Type": "application/json",
            "User-Agent": "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36",
            "Origin": "https://music.youtube.com",
            "Referer": "https://music.youtube.com/",
        },
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=12) as resp:
            data = json.loads(resp.read().decode("utf-8", "replace"))
        return parse_ytmusic_search(data, limit=limit)
    except Exception:  # noqa: BLE001
        return []


def search(query, limit=20):
    """Search YouTube Music songs (or look up one pasted video), falling back to YouTube search. Returns JSON."""
    if not (query or "").strip():
        return json.dumps({"ok": False, "code": "invalid", "error": "Type a song name or paste a link."})
    try:
        kind, target = resolve_input(query)
        if kind == "playlist":
            return json.dumps({"ok": False, "code": "playlist", "error": NO_PLAYLISTS})
        if kind == "url":
            return json.dumps({"ok": False, "code": "invalid",
                               "error": "Search opens YouTube links only. Use Add music for other sites."})
        if kind == "video":
            yt = _import_ytdlp()
            def attempt(extractor_args):
                with yt.YoutubeDL(_query_opts({"noplaylist": True}, extractor_args)) as ydl:
                    return ydl.extract_info(target, download=False, process=False)

            results = online_entries([_with_clients(attempt)])
        else:
            results = _search_ytmusic(target, int(limit))
            if not results:
                yt = _import_ytdlp()
                with yt.YoutubeDL(_query_opts({"extract_flat": "in_playlist"})) as ydl:
                    info = ydl.extract_info("ytsearch%d:%s" % (int(limit), target), download=False)
                results = online_entries(info.get("entries"))
        return json.dumps({"ok": True, "results": results})
    except Exception as exc:  # noqa: BLE001
        return _failure(exc)


class _Silent:
    def onStatus(self, percent, message):
        pass


def _skip_live(info, incomplete=False):
    return "live" if info.get("is_live") else None


def fetch_audio(video_id, out_dir, audio_format=None):
    """Fetch one video's audio into a temporary folder, for listening without saving it.

    The player can't open YouTube's audio URL by itself (the server refuses it), so this goes through
    yt-dlp exactly like a download does. Returns a JSON string.
    """
    if not _VIDEO_ID.match(video_id or ""):
        return json.dumps({"ok": False, "code": "invalid", "error": "That video id isn't valid."})
    try:
        yt = _import_ytdlp()
        os.makedirs(out_dir, exist_ok=True)
        extra = {"match_filter": _skip_live}
        if audio_format and str(audio_format).strip():
            fmt = str(audio_format).strip()
            extra["format"] = "ba/b" if fmt == "ba" else fmt

        def attempt(extractor_args):
            _, path = _run_once(yt, video_url(video_id), out_dir, _Silent(), extractor_args,
                                cancellable=False, extra=extra)
            return path

        return json.dumps({"ok": True, "file": _with_clients(attempt)})
    except Exception as exc:  # noqa: BLE001
        return _failure(exc)


def _download_cover(info, out_dir, stem, official=""):
    """Saves the official cover if there is one, otherwise the video's own picture. Returns the path or ""."""
    thumbnail = info.get("thumbnail")
    if not thumbnail:
        thumbs = [t for t in (info.get("thumbnails") or []) if t.get("url")]
        if thumbs:
            thumbnail = thumbs[-1]["url"]
    path = os.path.join(out_dir, stem + ".cover")
    for url in (official, thumbnail):
        if url and re.match(r"^https?://", url) and _save_image(url, path):
            return path
    return ""


def _save_image(url, path):
    try:
        with _http_get(url, timeout=15) as resp, open(path, "wb") as out:
            data = resp.read(6 * 1024 * 1024)
            out.write(data)
        if os.path.getsize(path) < 512:
            os.remove(path)
            return False
        return True
    except Exception:
        try:
            os.remove(path)
        except OSError:
            pass
        return False


def _pick_entry(info):
    if info and info.get("entries") is not None:
        entries = [e for e in info["entries"] if e]
        if not entries:
            raise ValueError("No results found for that search.")
        return entries[0]
    return info


def _run_once(yt, target, out_dir, listener, extractor_args, cancellable=True, extra=None):
    def hook(d):
        # Cancel belongs to downloads only, never to listening.
        if cancellable and (_cancel.is_set() or _asked_to_stop(listener)):
            raise Cancelled()
        status = d.get("status")
        if status == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate")
            done = d.get("downloaded_bytes") or 0
            pct = (done * 100.0 / total) if total else -1.0
            speed = d.get("speed")
            msg = "Downloading"
            if speed:
                msg += " - %.1f MB/s" % (speed / 1048576.0)
            listener.onStatus(float(min(pct, 99.0)) if pct >= 0 else -1.0, msg)
        elif status == "finished":
            listener.onStatus(99.5, "Finishing")

    opts = {
        "format": AUDIO_FORMAT,
        "outtmpl": os.path.join(out_dir, "%(extractor_key)s-%(id)s.%(ext)s"),
        "restrictfilenames": True,
        "noplaylist": True,
        "playlist_items": "1",
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "socket_timeout": SOCKET_TIMEOUT,
        "retries": 3,
        "fragment_retries": 3,
        "extractor_retries": 2,
        "concurrent_fragment_downloads": 3,
        "fixup": "never",
        "postprocessors": [],
        "cachedir": False,
        "ignoreerrors": False,
        "progress_hooks": [hook],
    }
    if extractor_args:
        opts["extractor_args"] = extractor_args
    if extra:
        opts.update(extra)

    listener.onStatus(-1.0, "Looking up track")
    with yt.YoutubeDL(opts) as ydl:
        info = _pick_entry(ydl.extract_info(target, download=True))
        if info.get("is_live") and "match_filter" in opts:
            raise ValueError("Live streams aren't supported.")
        downloads = info.get("requested_downloads") or []
        path = downloads[0].get("filepath") if downloads else None
        if not path:
            path = ydl.prepare_filename(info)
    if not path or not os.path.isfile(path) or os.path.getsize(path) == 0:
        raise ValueError("The download finished but no audio file was produced.")
    return info, path


def download(query, out_dir, listener, audio_format=None):
    """Download best audio for a search query or URL. Returns a JSON string."""
    _cancel.clear()
    if not (query or "").strip():
        return json.dumps({"ok": False, "error": "Type a song name or paste a link."})
    try:
        kind, target = resolve_input(query)
    except InvalidLink as exc:
        return _failure(exc)
    if kind == "playlist":
        return json.dumps({"ok": False, "code": "playlist", "error": NO_PLAYLISTS})
    if kind == "search":
        top = _search_ytmusic(target, 1)
        target = video_url(top[0]["video_id"]) if top else ("ytsearch1:" + target)
    try:
        yt = _import_ytdlp()
    except Exception as exc:
        return json.dumps({"ok": False, "error": "yt-dlp could not be loaded: %s" % _short_error(exc)})

    os.makedirs(out_dir, exist_ok=True)
    fmt = str(audio_format).strip() if audio_format and str(audio_format).strip() else ""
    if fmt == "ba":
        fmt = "ba/b"
    extra = {"format": fmt} if fmt else None
    # Every YouTube link form (youtu.be included) has been normalised above, so this check is reliable.
    attempts = list(YOUTUBE_CLIENT_ATTEMPTS) if kind in ("video", "search") else [None]
    errors = []
    saw_drm = False
    saw_fmt = False
    idx = 0
    retried_drm = False
    retried_fmt = False
    while idx < len(attempts):
        extractor_args = attempts[idx]
        idx += 1
        if _asked_to_stop(listener):
            return json.dumps({"ok": False, "cancelled": True, "error": "Download cancelled."})
        try:
            info, path = _run_once(yt, target, out_dir, listener, extractor_args, extra=extra)
            meta = normalise_metadata(info)
            stem = os.path.splitext(os.path.basename(path))[0]
            duration = info.get("duration")
            official = ""
            # Video pictures often differ from the real artwork. Other sites' pictures are the uploader's own.
            if info.get("extractor_key") == "Youtube" and meta["artist"] != "Unknown artist":
                listener.onStatus(99.5, "Finding cover art")
                official, official_album = cover_art.find_match(
                    meta["artist"], meta["title"], info.get("title") or "",
                    meta["album"], duration or 0,
                )
                if official_album and cover_art.should_use_album(meta["album"], meta["title"], official_album):
                    meta["album"] = official_album
            cover = _download_cover(info, out_dir, stem, official)
            labels = extract_tags(info)
            return json.dumps({
                "ok": True,
                "id": stem,
                "file": path,
                "ext": os.path.splitext(path)[1].lstrip("."),
                "title": meta["title"],
                "artist": meta["artist"],
                "lookup_artist": meta["lookup_artist"],
                "album": meta["album"],
                "genres": labels["genres"],
                "tags": labels["tags"],
                "duration": float(duration) if duration else 0.0,
                "cover": cover,
                "source_url": info.get("webpage_url") or info.get("original_url") or target,
            })
        except BaseException as exc:  # noqa: BLE001 - we must also catch Cancelled
            if _cancel.is_set() or _asked_to_stop(listener) or isinstance(exc, Cancelled):
                return json.dumps({"ok": False, "cancelled": True, "error": "Download cancelled."})
            if isinstance(exc, (KeyboardInterrupt, SystemExit)):
                raise
            errors.append(exc)
            code = classify_error(exc)[0]
            if code == "drm":
                saw_drm = True
            if "requested format is not available" in str(exc).lower():
                saw_fmt = True
            if code in _FINAL_CODES:
                break
            if idx == len(attempts) and saw_fmt and not retried_fmt:
                retried_fmt = True
                extra = {"format": "bestaudio/best"}
                attempts.append(YOUTUBE_CLIENT_ATTEMPTS[0] if kind in ("video", "search") else None)
            elif idx == len(attempts) and saw_drm and not retried_drm and kind in ("video", "search"):
                retried_drm = True
                time.sleep(0.8)
                attempts.append(YOUTUBE_CLIENT_ATTEMPTS[0])
            else:
                time.sleep(0.3)
    return _failure(_most_useful(errors))
