"""Unit tests for the pure-Python parts of the yt-dlp bridge (no network, no yt-dlp needed).

Run locally:  pip install pytest && pytest tests -q
The optional integration test needs yt-dlp and is enabled with YTDL_INTEGRATION=1.
"""
import io
import json
import os
import threading
import wave
import zipfile
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

import pytest

import ytdl_bridge as b


def test_build_target_url_and_search():
    assert b.build_target("https://example.com/a.mp3") == "https://example.com/a.mp3"
    assert b.build_target("  daft punk one more time ") == "ytsearch1:daft punk one more time"
    assert b.build_target("HTTP://X.org/y") == "HTTP://X.org/y"


def test_split_artist_title_from_upload_title():
    m = b.normalise_metadata({"title": "Daft Punk - One More Time (Official Video)", "uploader": "Daft Punk"})
    assert m["artist"] == "Daft Punk"
    assert m["title"] == "One More Time"


def test_prefers_structured_music_metadata():
    m = b.normalise_metadata({
        "track": "Digital Love", "artist": "Daft Punk", "album": "Discovery",
        "title": "Daft Punk - Digital Love (Official Audio)", "uploader": "Daft Punk - Topic",
    })
    assert (m["title"], m["artist"], m["album"]) == ("Digital Love", "Daft Punk", "Discovery")


def test_topic_channel_and_noise_removed():
    m = b.normalise_metadata({"title": "Blinding Lights [Official Music Video]", "uploader": "The Weeknd - Topic"})
    assert m["artist"] == "The Weeknd"
    assert m["title"] == "Blinding Lights"


def test_feat_tail_removed_and_lookup_artist():
    m = b.normalise_metadata({"title": "Artist One, Artist Two - Song (feat. Someone)", "uploader": "x"})
    assert m["title"] == "Song"
    assert m["lookup_artist"] == "Artist One"


def test_title_with_artist_prefix_when_artist_known():
    m = b.normalise_metadata({"title": "Adele - Hello", "artist": "Adele"})
    assert m["title"] == "Hello"


def test_unknowns_do_not_crash():
    m = b.normalise_metadata({})
    assert m["title"] == "Unknown title" and m["artist"] == "Unknown artist"


def test_extract_tags_splits_genres_and_drops_generic_categories():
    out = b.extract_tags({
        "genre": "Hip-Hop/Rap, R&B",
        "categories": ["Music"],
        "tags": ["Lo-Fi", "lo-fi", "#chill", "https://x.example/y", "official video", "a" * 60],
    })
    assert out["genres"] == ["Hip-Hop", "Rap", "R&B"]
    assert out["tags"] == ["Lo-Fi", "chill", "official video"]  # dup, URL, over-long and "Music" dropped


def test_extract_tags_accepts_lists_and_missing_fields():
    assert b.extract_tags({}) == {"genres": [], "tags": []}
    out = b.extract_tags({"genres": ["Jazz", "", None], "tags": None, "categories": ["Gaming"]})
    assert out == {"genres": ["Jazz"], "tags": ["Gaming"]}


def test_extract_tags_is_capped():
    out = b.extract_tags({"tags": ["t%d" % i for i in range(100)], "genre": ",".join("g%d" % i for i in range(20))})
    assert len(out["tags"]) == 25 and len(out["genres"]) == 5


def test_short_error_mapping():
    assert "403" in b._short_error(Exception("ERROR: unable: HTTP Error 403: Forbidden"))
    assert "sign-in" in b._short_error(Exception("Sign in to confirm you're not a bot"))
    assert b._short_error(Exception("\x1b[0;31mERROR:\x1b[0m boom")).endswith("boom")


def test_version_key_ordering():
    assert b._version_key("2026.10.5") > b._version_key("2026.9.30")
    assert b._version_key("unknown") == ()


def test_newest_update_dir(tmp_path):
    for v in ("2026.1.1", "2026.10.2", "2026.9.9"):
        pkg = tmp_path / v / "yt_dlp"
        pkg.mkdir(parents=True)
        (pkg / "__init__.py").write_text("")
    (tmp_path / "junk").mkdir()
    assert b._newest_update_dir(str(tmp_path)).endswith("2026.10.2")
    assert b._newest_update_dir(str(tmp_path / "missing")) is None


def test_safe_extract_blocks_zip_slip(tmp_path):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as zf:
        zf.writestr("yt_dlp/ok.py", "x=1")
        zf.writestr("yt_dlp/../../evil.py", "boom")
    buf.seek(0)
    with zipfile.ZipFile(buf) as zf:
        with pytest.raises(ValueError):
            b._safe_extract(zf, "yt_dlp/", str(tmp_path / "dest"))


def test_safe_extract_happy_path(tmp_path):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as zf:
        zf.writestr("yt_dlp/__init__.py", "")
        zf.writestr("yt_dlp/sub/mod.py", "x=1")
        zf.writestr("other/ignored.py", "x=1")
    buf.seek(0)
    with zipfile.ZipFile(buf) as zf:
        assert b._safe_extract(zf, "yt_dlp/", str(tmp_path)) == 2
    assert (tmp_path / "yt_dlp" / "sub" / "mod.py").exists()
    assert not (tmp_path / "other").exists()


def test_empty_query_is_rejected_without_importing_ytdlp():
    out = json.loads(b.download("   ", "/tmp/x", object()))
    assert out["ok"] is False


@pytest.mark.skipif(not os.environ.get("YTDL_INTEGRATION"), reason="needs yt-dlp; set YTDL_INTEGRATION=1")
def test_integration_direct_audio_link(tmp_path):
    """End-to-end through yt-dlp's generic extractor using a local WAV file (no ffmpeg involved)."""
    serve = tmp_path / "srv"
    serve.mkdir()
    with wave.open(str(serve / "tone.wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(8000)
        w.writeframes(b"\x00\x10" * 8000)
    handler = lambda *a, **k: SimpleHTTPRequestHandler(*a, directory=str(serve), **k)  # noqa: E731
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    events = []

    class L:
        def onStatus(self, pct, msg):
            events.append((pct, msg))

    try:
        b.init(str(tmp_path / "upd"))
        url = "http://127.0.0.1:%d/tone.wav" % server.server_address[1]
        out = json.loads(b.download(url, str(tmp_path / "out"), L()))
    finally:
        server.shutdown()
    assert out["ok"], out
    assert os.path.getsize(out["file"]) > 1000
    assert events


# ---------------------------------------------------------------------------------------------
# Link handling, errors, search / playlist / stream helpers
# ---------------------------------------------------------------------------------------------

VID = "dQw4w9WgXcQ"
CLEAN = "https://www.youtube.com/watch?v=" + VID


def test_every_video_link_form_becomes_the_same_clean_url():
    for text in (
        "https://www.youtube.com/watch?v=" + VID,
        "https://youtube.com/watch?v=" + VID + "&list=PL123&index=4&t=30s",
        "https://youtu.be/" + VID,
        "https://youtu.be/" + VID + "?si=abcDEF123",
        "https://music.youtube.com/watch?v=" + VID + "&si=x",
        "https://m.youtube.com/watch?feature=share&v=" + VID,
        "https://www.youtube.com/shorts/" + VID,
        "youtu.be/" + VID,
        "www.youtube.com/watch?v=" + VID,
        "Some Song https://youtu.be/" + VID + "?si=1",
        "<https://youtu.be/" + VID + ">",
    ):
        assert b.build_target(text) == CLEAN, text


def test_playlist_links_are_refused_but_a_video_inside_one_still_works():
    listed = "https://www.youtube.com/playlist?list=PLabc&si=1"
    for result in (b.search(listed), b.download(listed, "/tmp/x", object())):
        assert json.loads(result)["code"] == "playlist"
    assert b.build_target("https://www.youtube.com/watch?v=%s&list=RD%s" % (VID, VID)) == CLEAN
    assert b.parse_youtube("https://www.youtube.com/embed/videoseries?list=PLabc")["video_id"] is None


def test_broken_youtube_links_are_rejected_and_lookalikes_left_alone():
    for text in ("https://www.youtube.com/watch?v=short", "https://www.youtube.com/@somebody", "https://youtu.be/"):
        with pytest.raises(b.InvalidLink):
            b.resolve_input(text)
    assert b.parse_youtube("https://notyoutube.com/watch?v=" + VID) is None
    assert b.resolve_input("how to youtube.com")[0] == "search"


def test_invalid_links_fail_without_importing_ytdlp():
    bad = json.loads(b.download("https://youtu.be/nope", "/tmp/x", object()))
    assert bad["ok"] is False and bad["code"] == "invalid"
    assert json.loads(b.fetch_audio("../x", "/tmp/x"))["code"] == "invalid"


def test_error_codes():
    cases = {
        "ERROR: [youtube] x: Private video. Sign in if you've been granted access": "private",
        "ERROR: [youtube] x: Video unavailable": "unavailable",
        "Sign in to confirm your age": "age",
        "Sign in to confirm you\u2019re not a bot": "sign_in",
        "Unable to download webpage: <urlopen error timed out>": "network",
        "Unable to download webpage: HTTP Error 404: Not Found": "unavailable",
        "ERROR: [youtube] x: This video is DRM protected": "drm",
        "something odd": "other",
    }
    for text, code in cases.items():
        assert b.classify_error(Exception(text))[0] == code, text


def test_with_clients_retries_transient_drm_error(monkeypatch):
    monkeypatch.setattr(b.time, "sleep", lambda _: None)
    seen = []

    def flaky(extractor_args):
        seen.append(extractor_args)
        if len(seen) <= len(b.YOUTUBE_CLIENT_ATTEMPTS):
            raise Exception("ERROR: [youtube] x: This video is DRM protected")
        return "ok"

    assert b._with_clients(flaky) == "ok"
    assert len(seen) == len(b.YOUTUBE_CLIENT_ATTEMPTS) + 1
    assert seen[-1] == b.YOUTUBE_CLIENT_ATTEMPTS[0]


def test_online_entries_skip_unplayable_and_duplicates():
    good = {"id": VID, "title": "Rick Astley - Never Gonna Give You Up (Official Video)",
            "channel": "Rick Astley", "duration": 212}
    out = b.online_entries([good, good, None, {"id": "UC" + "x" * 22, "title": "a channel"},
                            {"id": "aaaaaaaaaaa", "title": "[Private video]"}])
    assert len(out) == 1
    assert (out[0]["artist"], out[0]["song"], out[0]["duration"]) == ("Rick Astley", "Never Gonna Give You Up", 212.0)


def test_fetch_audio_uses_the_download_path_and_ignores_an_old_cancel(tmp_path):
    class FakeYDL:
        def __init__(self, opts):
            self.opts = opts

        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        def extract_info(self, url, download):
            path = self.opts["outtmpl"] % {"extractor_key": "Youtube", "id": VID, "ext": "m4a"}
            with open(path, "wb") as handle:
                handle.write(b"audio")
            for hook in self.opts["progress_hooks"]:
                hook({"status": "finished"})
            return {"id": VID, "requested_downloads": [{"filepath": path}]}

    real = b._import_ytdlp
    b._import_ytdlp = lambda: type("Fake", (), {"YoutubeDL": FakeYDL})
    b.cancel()
    try:
        result = json.loads(b.fetch_audio(VID, str(tmp_path)))
    finally:
        b._import_ytdlp = real
        b._cancel.clear()
    assert result["ok"], result
    assert result["file"].endswith("Youtube-%s.m4a" % VID)


def test_download_stops_when_its_own_listener_is_cancelled(tmp_path):
    class Stopped:
        def onStatus(self, percent, message):
            pass

        def isCancelled(self):
            return True

    real = b._import_ytdlp
    b._import_ytdlp = lambda: type("Fake", (), {"YoutubeDL": None})
    try:
        result = json.loads(b.download("https://youtu.be/" + VID, str(tmp_path), Stopped()))
    finally:
        b._import_ytdlp = real
    assert result["cancelled"], result


def test_parse_ytmusic_search_extracts_songs():
    sample = {
        "contents": {
            "tabbedSearchResultsRenderer": {
                "tabs": [{
                    "tabRenderer": {
                        "content": {
                            "sectionListRenderer": {
                                "contents": [{
                                    "musicShelfRenderer": {
                                        "contents": [{
                                            "musicResponsiveListItemRenderer": {
                                                "playlistItemData": {"videoId": VID},
                                                "flexColumns": [
                                                    {"musicResponsiveListItemFlexColumnRenderer": {
                                                        "text": {"runs": [{"text": "Batsın Bu Dünya"}]}
                                                    }},
                                                    {"musicResponsiveListItemFlexColumnRenderer": {
                                                        "text": {"runs": [
                                                            {
                                                                "text": "Orhan Gencebay",
                                                                "navigationEndpoint": {
                                                                    "browseEndpoint": {
                                                                        "browseEndpointContextSupportedConfigs": {
                                                                            "browseEndpointContextMusicConfig": {
                                                                                "pageType": "MUSIC_PAGE_TYPE_ARTIST"
                                                                            }
                                                                        }
                                                                    }
                                                                },
                                                            },
                                                            {"text": " \u2022 "},
                                                            {
                                                                "text": "Batsın Bu Dünya",
                                                                "navigationEndpoint": {
                                                                    "browseEndpoint": {
                                                                        "browseEndpointContextSupportedConfigs": {
                                                                            "browseEndpointContextMusicConfig": {
                                                                                "pageType": "MUSIC_PAGE_TYPE_ALBUM"
                                                                            }
                                                                        }
                                                                    }
                                                                },
                                                            },
                                                            {"text": " \u2022 "},
                                                            {"text": "5:18"},
                                                        ]}
                                                    }},
                                                ],
                                                "thumbnail": {
                                                    "musicThumbnailRenderer": {
                                                        "thumbnail": {
                                                            "thumbnails": [{"url": "https://lh3.googleusercontent.com/cover=w226-h226"}]
                                                        }
                                                    }
                                                },
                                            }
                                        }]
                                    }
                                }]
                            }
                        }
                    }
                }]
            }
        }
    }
    rows = b.parse_ytmusic_search(sample, limit=10)
    assert len(rows) == 1
    assert rows[0]["video_id"] == VID
    assert rows[0]["song"] == "Batsın Bu Dünya"
    assert rows[0]["artist"] == "Orhan Gencebay"
    assert rows[0]["duration"] == 318.0
    assert rows[0]["thumbnail"].startswith("https://lh3.googleusercontent.com/")


def test_search_uses_ytmusic_and_falls_back_to_ytsearch():
    real_ytm = b._search_ytmusic
    real_imp = b._import_ytdlp
    try:
        # 1. When YouTube Music returns songs, yt-dlp is not even invoked.
        b._search_ytmusic = lambda q, limit=20: [{"video_id": VID, "title": "Song", "channel": "Orhan Gencebay",
                                                  "song": "Song", "artist": "Orhan Gencebay",
                                                  "lookup_artist": "Orhan Gencebay", "duration": 200.0,
                                                  "thumbnail": "https://i.ytimg.com/vi/%s/mqdefault.jpg" % VID}]
        b._import_ytdlp = lambda: (_ for _ in ()).throw(AssertionError("should not fall back"))
        res = json.loads(b.search("orhan"))
        assert res["ok"] and len(res["results"]) == 1
        assert res["results"][0]["artist"] == "Orhan Gencebay"

        # 2. When YouTube Music returns empty, search falls back to ytsearch.
        b._search_ytmusic = lambda q, limit=20: []

        class FakeYdl:
            def __init__(self, opts):
                self.opts = opts

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def extract_info(self, target, download=False):
                assert target.startswith("ytsearch")
                return {"entries": [{"id": VID, "title": "Orhan Gencebay - Hatasız Kul Olmaz",
                                     "channel": "Orhan Gencebay", "duration": 240}]}

        b._import_ytdlp = lambda: type("Fake", (), {"YoutubeDL": FakeYdl})
        res2 = json.loads(b.search("orhan"))
        assert res2["ok"] and len(res2["results"]) == 1
        assert res2["results"][0]["video_id"] == VID
    finally:
        b._search_ytmusic = real_ytm
        b._import_ytdlp = real_imp

