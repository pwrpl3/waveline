import cover_art as c
import ytdl_bridge as b


def song(title="Digital Love", artist="Daft Punk", album="Discovery", image="real", album_artist="", duration=301):
    return {"title": title, "artist": artist, "album": album, "image": image,
            "album_artist": album_artist, "duration": duration}


def pick(candidates, raw="Daft Punk - Digital Love (Official Video)", **kw):
    return c.pick(candidates, "Daft Punk", "Digital Love", raw, **kw)


def test_prefers_the_real_album_over_compilations():
    found = [song(album="Now Hits", album_artist="Various Artists", image="various"),
             song(album="The Best of Daft Punk", image="best"), song()]
    assert pick(found) == "real"


def test_rejects_other_artists_songs_and_versions():
    assert pick([song(artist="Somebody Else")]) == ""
    assert pick([song(title="Digital Love Affair")]) == ""
    assert pick([song(title="Digital Love (Live)")]) == ""
    assert pick([song()], raw="Daft Punk - Digital Love (Slowed)") == ""
    assert pick([song(title="Digital Love (B Remix)")], raw="Daft Punk - Digital Love (A Remix)") == ""


def test_matches_turkish_spelling_guests_and_edition_notes():
    found = [{**song(), "title": "Işık (feat. Başka Biri) - Remastered 2011", "artist": "Şebnem & Biri"}]
    assert c.pick(found, "Sebnem", "Isik", "Sebnem - Isik (Official Klip)") == "real"


def test_falls_back_to_deezer_then_to_nothing(monkeypatch):
    deezer = {"data": [{"title": "Digital Love", "artist": {"name": "Daft Punk"}, "duration": 301,
                        "album": {"title": "Discovery", "cover_xl": "https://d/x.jpg"}}]}

    def fake(url, params):
        if "itunes" in url:
            raise OSError("offline")
        return deezer

    monkeypatch.setattr(c, "_get_json", fake)
    assert c.find("Daft Punk", "Digital Love") == "https://d/x.jpg"
    monkeypatch.setattr(c, "_get_json", lambda url, params: {})
    assert c.find("Daft Punk", "Digital Love") == ""


def test_youtube_picture_is_used_when_the_official_one_cannot_be_saved(monkeypatch, tmp_path):
    asked = []

    def fake(url, path):
        asked.append(url)
        return "ytimg" in url

    monkeypatch.setattr(b, "_save_image", fake)
    info = {"thumbnail": "https://i.ytimg.com/x.jpg"}
    assert b._download_cover(info, str(tmp_path), "s", "https://official/x.jpg").endswith("s.cover")
    assert asked == ["https://official/x.jpg", "https://i.ytimg.com/x.jpg"]


def test_prefers_studio_album_over_single_and_extracts_album_title():
    found = [
        song(title="Loser", artist="Tame Impala", album="Loser - Single", image="single-art", duration=230),
        song(title="Loser", artist="Tame Impala", album="Deadbeat", image="album-art", duration=230),
    ]
    image, album = c.pick_match(found, "Tame Impala", "Loser", "Tame Impala - Loser", album="Loser", duration=230)
    assert image == "album-art"
    assert album == "Deadbeat"
    assert c.should_use_album("Loser", "Loser", album)
    assert c.should_use_album("", "Loser", album)
    assert not c.should_use_album("Currents", "Let It Happen", "Deadbeat")

