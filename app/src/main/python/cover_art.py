"""Finds a song's official cover art in public music catalogues (iTunes, then Deezer).

A video thumbnail is often a still or a fan edit. A catalogue picture is only used when the artist,
the title and the version all match, because another song's cover is worse than the thumbnail.
"""
import json
import re
import unicodedata
import urllib.parse
import urllib.request

TIMEOUT = 6
UA = "Waveline/1.0"

_VERSION = re.compile(r"\b(remix|live|canli|acoustic|akustik|unplugged|instrumental|karaoke|cover|demo|"
                      r"sped up|slowed|nightcore|reverb|8d)\b")
_SAME_WORD = {"canli": "live", "akustik": "acoustic"}
_ARTIST_SPLIT = re.compile(r"\s*(?:,|&|;|\+|\bfeat\.?(?=\s)|\bft\.?(?=\s)|\bfeaturing\b|\s(?:x|and|ve)\s)\s*",
                           re.IGNORECASE)
_SECOND_HAND = re.compile(r"\b(greatest hits|best of|compilation|karaoke|tribute|now that s|live at|live in)\b")


def fold(text):
    """Lower case without accents or punctuation; the Turkish dotless i counts as i."""
    text = unicodedata.normalize("NFKD", text or "")
    text = "".join(c for c in text if not unicodedata.combining(c)).casefold().replace("\u0131", "i")
    return " ".join("".join(c if c.isalnum() else " " for c in text).split())


def _squash(text):
    return fold(text).replace(" ", "")


def core_title(title):
    """A title without what uploaders and catalogues tack on: brackets, guests, edition notes."""
    text = re.split(r"\s(?:\||//)\s", title or "")[0]
    text = re.sub(r"[\(\[\{][^\)\]\}]*[\)\]\}]", " ", text)
    text = re.sub(r"\s(?:feat\.?|ft\.?|featuring)\s.*$", "", text, flags=re.IGNORECASE)
    text = re.sub(r"\s-\s(?:single|ep|(?:\d{4}\s)?remaster(?:ed)?(?:\s\d{4})?|radio edit|single version|"
                  r"album version)\s*$", "", text.strip(), flags=re.IGNORECASE)
    text = re.sub(r"\s(?:official(?:\s+(?:music|lyric))?(?:\s+(?:video|audio|klip))?|(?:music|lyric)\s+video|"
                  r"video\s+klip)\s*$", "", text, flags=re.IGNORECASE)
    return " ".join(text.split()) or (title or "").strip()


def _version_words(title):
    return sorted(_SAME_WORD.get(w, w) for w in _VERSION.findall(fold(title)))


def _version(title):
    """What makes this a different recording, including who made a remix."""
    remix = re.search(r"[\(\[]([^\(\)\[\]]*remix[^\(\)\[\]]*)[\)\]]", title or "", re.IGNORECASE)
    return _version_words(title) + ([_squash(remix.group(1))] if remix else [])


def same_artist(wanted, found):
    a = [p for p in map(_squash, _ARTIST_SPLIT.split(wanted or "")) if p]
    b = [p for p in map(_squash, _ARTIST_SPLIT.split(found or "")) if p]
    return bool(a and b) and (a[0] in b or b[0] in a)


_SINGLE_SUFFIX = re.compile(r"\s*-\s*(?:single|ep)\s*$", re.IGNORECASE)


def clean_album(album):
    """Strip catalogue suffixes like ' - Single' or ' - EP' from an album title."""
    return _SINGLE_SUFFIX.sub("", (album or "").strip()).strip()


def is_single_album(album, title):
    """True when [album] is empty, marked '- Single'/'- EP', or just repeats the song's own title."""
    raw = (album or "").strip()
    if not raw or _SINGLE_SUFFIX.search(raw):
        return True
    t = _squash(core_title(title))
    a = _squash(core_title(clean_album(raw)))
    return bool(t and a and a == t)


def should_use_album(current_album, title, official_album):
    """True when [official_album] is a real album title that improves on a missing or single-release tag."""
    clean = clean_album(official_album)
    if not clean:
        return False
    if not (current_album or "").strip():
        return True
    return is_single_album(current_album, title) and not is_single_album(clean, title)


def pick_match(candidates, artist, title, raw_title="", album="", duration=0):
    """Return (image_url, album_title) for the best matching studio release, or ('', '')."""
    wanted_title = _squash(core_title(title))
    prefer_wanted_album = bool((album or "").strip()) and not is_single_album(album, title)
    wanted_album = _squash(core_title(clean_album(album))) if prefer_wanted_album else ""
    wanted_version = _version(raw_title or title)
    matches = []
    for position, c in enumerate(candidates):
        if not (c["image"] and wanted_title
                and _squash(core_title(c["title"])) == wanted_title
                and same_artist(artist, c["artist"])
                and _version(c["title"]) == wanted_version
                and "various" not in fold(c["album_artist"])):
            continue
        cand_album = clean_album(c["album"])
        rank = (
            bool(wanted_album) and _squash(core_title(cand_album)) != wanted_album,
            bool(_SECOND_HAND.search(fold(c["album"]))),
            is_single_album(c["album"], title),
            bool(duration and c["duration"]) and abs(c["duration"] - duration) > 10,
            position,
        )
        matches.append((rank, c["image"], cand_album))
    if not matches:
        return "", ""
    _, image, best_album = min(matches)
    return image, best_album


def pick(candidates, artist, title, raw_title="", album="", duration=0):
    """The picture of the best candidate that is clearly this song, or ""."""
    return pick_match(candidates, artist, title, raw_title, album, duration)[0]


def _get_json(url, params):
    req = urllib.request.Request(url + "?" + urllib.parse.urlencode(params), headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=TIMEOUT) as resp:
        return json.loads(resp.read().decode("utf-8"))


def _itunes(term):
    data = _get_json("https://itunes.apple.com/search",
                     {"term": term, "media": "music", "entity": "song", "limit": 25})
    return [{
        "title": r.get("trackName") or "",
        "artist": r.get("artistName") or "",
        "album": r.get("collectionName") or "",
        "album_artist": r.get("collectionArtistName") or "",
        "duration": (r.get("trackTimeMillis") or 0) / 1000.0,
        "image": (r.get("artworkUrl100") or "").replace("100x100bb", "600x600bb"),
    } for r in data.get("results", [])]


def _deezer(term):
    data = _get_json("https://api.deezer.com/search", {"q": term, "limit": 25})
    return [{
        "title": r.get("title") or "",
        "artist": (r.get("artist") or {}).get("name") or "",
        "album": (r.get("album") or {}).get("title") or "",
        "album_artist": "",
        "duration": r.get("duration") or 0,
        "image": (r.get("album") or {}).get("cover_xl") or "",
    } for r in data.get("data", [])]


def find_match(artist, title, raw_title="", album="", duration=0):
    """Return (image_url, album_title) for the official release, or ('', '') if uncertain. Never raises."""
    main_artist = _ARTIST_SPLIT.split(artist or "")[0]
    term = " ".join([main_artist, core_title(title)] + _version_words(raw_title or title))
    for source in (_itunes, _deezer):
        try:
            image, found_album = pick_match(source(term), artist, title, raw_title, album, duration)
        except Exception:  # noqa: BLE001 - artwork must never fail a download
            continue
        if image:
            return image, found_album
    return "", ""


def find(artist, title, raw_title="", album="", duration=0):
    """An image URL for the official cover, or "" if none is certain. Never raises."""
    return find_match(artist, title, raw_title, album, duration)[0]
