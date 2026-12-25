import json

import playlist_import as p


def script(ident, data):
    return '<script id="%s" type="application/json">%s</script>' % (ident, json.dumps(data))


def test_spotify_and_apple_pages():
    entity = {"name": "Mix", "trackList": [{"title": "Song", "subtitle": "A", "duration": 2000}]}
    name, tracks = p.parse_spotify(script("__NEXT_DATA__", {"props": {"pageProps": {"state": {"data": {"entity": entity}}}}}))
    assert (name, tracks[0]["artist"], tracks[0]["duration"]) == ("Mix", "A", 2.0)
    data = [{"items": [{"id": "1", "title": "Song", "artistName": "A", "duration": 2000}]}]
    assert p.parse_apple(script("serialized-server-data", data))[1][0]["title"] == "Song"


def test_text_list_and_matching():
    assert p.parse_text("1. A - Song\n\nOther")[1][0]["artist"] == "A"
    results = [{"title": "Song (Live)", "duration": 200}, {"title": "Song", "duration": 201}]
    assert p.pick(results, "Song", 200)["title"] == "Song"
