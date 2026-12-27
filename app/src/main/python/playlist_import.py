"""Reads track lists from playlist links or pasted text, and matches songs on YouTube."""
import html
import json
import re
import urllib.parse
import urllib.request

import ytdl_bridge as yb

MAX_TRACKS = 1000
_VERSIONS = ("live", "cover", "remix", "karaoke", "instrumental", "sped up", "slowed", "nightcore", "8d")


def _open(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0", "Accept-Language": "en"})
    return urllib.request.urlopen(req, timeout=yb.SOCKET_TIMEOUT)


def _page(url):
    with _open(url) as resp:
        return resp.read().decode("utf-8", "replace"), resp.geturl()


def _track(title, artist="", seconds=0, url=""):
    return {"title": title.strip(), "artist": artist.replace("\xa0", " ").strip(),
            "duration": float(seconds or 0), "url": url}


def _script(page, ident):
    found = re.search(r'<script[^>]*id="?%s"?[^>]*>(.*?)</script>' % ident, page, re.S)
    if not found:
        raise ValueError("The page layout changed, so the song list couldn't be read.")
    return json.loads(found.group(1))


def parse_spotify(page):
    entity = _script(page, "__NEXT_DATA__")["props"]["pageProps"]["state"]["data"]["entity"]
    track_list = entity.get("trackList")
    if track_list:
        tracks = [_track(t["title"], t.get("subtitle", ""), (t.get("duration") or 0) / 1000)
                  for t in track_list]
        return entity.get("name") or "Spotify playlist", tracks
    if entity.get("type") == "track" and entity.get("name"):
        artists = ", ".join(a.get("name", "") for a in (entity.get("artists") or []) if a.get("name"))
        return entity["name"], [_track(entity["name"], artists, (entity.get("duration") or 0) / 1000)]
    return entity.get("name") or "Spotify playlist", []


def parse_apple(page):
    found = {}

    def walk(node):
        if isinstance(node, dict):
            if node.get("title") and node.get("artistName") and isinstance(node.get("duration"), (int, float)):
                key = node.get("id") or (node["title"], node["artistName"])
                found.setdefault(str(key), _track(node["title"], node["artistName"], node["duration"] / 1000))
            node = list(node.values())
        if isinstance(node, list):
            for child in node:
                walk(child)

    walk(_script(page, "serialized-server-data"))
    name = re.search(r'property="og:title" content="([^"]*)"', page)
    name = html.unescape(name.group(1)).replace(" on Apple\xa0Music", "").replace(" on Apple Music", "") if name else ""
    return name or "Apple Music playlist", list(found.values())


def _deezer_api(url):
    data = json.loads(_page(url)[0])
    if "error" in data:
        raise ValueError("Deezer can't open that playlist. Check that it is public.")
    return data


def _deezer(url):
    if not re.search(r"/(playlist|album)/\d+", url):
        url = _page(url)[1]  # short share link
    found = re.search(r"/(playlist|album)/(\d+)", url)
    if not found:
        raise ValueError("That Deezer link isn't a playlist or album.")
    base = "https://api.deezer.com/%s/%s" % found.groups()
    name = _deezer_api(base)["title"]
    tracks, nxt = [], base + "/tracks?limit=100"
    while nxt and len(tracks) < MAX_TRACKS:
        data = _deezer_api(nxt)
        tracks += [_track(t["title"], t["artist"]["name"], t.get("duration")) for t in data["data"]]
        nxt = data.get("next")
    return name, tracks


def _ytdlp(url):
    link = yb.parse_youtube(url)
    if link and link["playlist_id"] and not link["playlist_id"].startswith("RD"):
        url = "https://www.youtube.com/playlist?list=" + link["playlist_id"]
    yt = yb._import_ytdlp()
    with yt.YoutubeDL(yb._query_opts({"extract_flat": "in_playlist", "playlistend": MAX_TRACKS})) as ydl:
        info = ydl.extract_info(url, download=False)
    tracks = []
    for n, e in enumerate(info.get("entries") or [], 1):
        target = (e or {}).get("url") or (e or {}).get("webpage_url")
        if not target or e.get("title") in ("[Private video]", "[Deleted video]"):
            continue
        if link:
            target = yb.video_url(e["id"])
        slug = urllib.parse.urlsplit(target).path.rstrip("/").split("/")[-1].replace("-", " ")
        title = e.get("title") or (slug if not slug.isdigit() else "Track %d" % n)
        tracks.append(_track(title, e.get("channel") or e.get("uploader") or "", e.get("duration"), target))
    return info.get("title") or "Imported playlist", tracks


def parse_text(text):
    tracks = []
    for line in text.splitlines():
        line = re.sub(r"^\s*\d+[.)]\s+", "", line).strip()
        if not line:
            continue
        parts = re.split(r"\s+[-–—]\s+", line, maxsplit=1)
        tracks.append(_track(parts[1], parts[0]) if len(parts) == 2 else _track(line))
    return "Imported songs", tracks


def read(text):
    try:
        url = yb.extract_url(text)
        truncated = False
        if url is None:
            name, tracks = parse_text(text)
        else:
            host = (urllib.parse.urlsplit(url).hostname or "").lower()
            if host in ("open.spotify.com", "spotify.link"):
                if host == "spotify.link":
                    url = _page(url)[1]
                found = re.search(r"/(playlist|album|track)/([A-Za-z0-9]+)", url)
                if not found:
                    raise ValueError("That Spotify link isn't a playlist, album or track.")
                name, tracks = parse_spotify(_page("https://open.spotify.com/embed/%s/%s" % found.groups())[0])
                truncated = len(tracks) >= 100
            elif host == "music.apple.com":
                name, tracks = parse_apple(_page(url)[0])
                truncated = len(tracks) >= 300
            elif host.endswith("deezer.com") or host == "deezer.page.link":
                name, tracks = _deezer(url)
            else:
                name, tracks = _ytdlp(url)
        if not tracks:
            raise ValueError("No songs found. Check that the playlist is public.")
        return json.dumps({"ok": True, "name": name, "truncated": truncated, "tracks": tracks[:MAX_TRACKS]})
    except Exception as exc:  # noqa: BLE001
        return yb._failure(exc)


def pick(results, title, duration):
    """The result closest in length that isn't an unwanted live/cover/remix version."""
    def penalty(item):
        index, entry = item
        score = index * 3
        for word in _VERSIONS:
            pattern = r"\b%s\b" % word
            if re.search(pattern, entry["title"].lower()) and not re.search(pattern, title.lower()):
                score += 40
        if duration and entry["duration"]:
            score += min(abs(entry["duration"] - duration), 120)
        return score

    return min(enumerate(results), key=penalty)[1]


def match(title, artist, duration):
    reply = json.loads(yb.search(("%s %s" % (artist, title)).strip(), 5))
    if not reply.get("ok") or not reply["results"]:
        return json.dumps({"ok": False, "error": reply.get("error") or "No match found."})
    best = pick(reply["results"], title, duration)
    return json.dumps({"ok": True, "url": yb.video_url(best["video_id"])})
