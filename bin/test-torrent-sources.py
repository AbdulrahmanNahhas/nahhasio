#!/usr/bin/env python3
"""Loopback-only torrent source API acceptance, invoked by test-compose-viewer."""
import json
import os
import signal
from pathlib import Path
import subprocess
import sys
import time
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen

WORK = "97100000-0000-4000-8000-000000000001"
SECRET = "fixture-addon-credential"
TRACKER = "https://example.invalid/fixture-tracker"


def addon(root, helper):
    seed = subprocess.Popen(
        [helper, root / "library" / "motion.mp4"],
        stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True,
    )
    port, info_hash, index, other_index = seed.stdout.readline().split()
    (root / "addon-peer").write_text(port)
    (root / "addon-seed-pid").write_text(str(seed.pid))
    (root / "addon-hash").write_text(info_hash)

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def do_GET(self):
            assert self.path.startswith(f"/{SECRET}/stream/series/tt1234567:1:")
            with (root / "addon-requests").open("a") as log:
                log.write(self.path.rsplit("/", 1)[-1] + "\n")
            if (root / "provider-outage").exists():
                self.send_error(503)
                return
            supplied_hash = "b" * 64 if (root / "unavailable-peers").exists() else info_hash
            file_index = other_index if self.path.endswith(":3.json") else index
            streams = [
                {"infoHash": supplied_hash, "fileIdx": int(file_index), "name": SECRET,
                 "title": f"1080p Dual Audio 🇯🇵 {TRACKER}", "sources": [f"tracker:{TRACKER}"]},
                {"url": "https://example.invalid/private-source"},
            ]
            body = json.dumps({"streams": streams}).encode()
            self.send_response(200)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

    with HTTPServer(("127.0.0.1", 0), Handler) as server:
        temporary = root / "addons.tmp"
        temporary.write_text(json.dumps([
            {"name": name, "url": f"http://127.0.0.1:{server.server_port}", "config": SECRET}
            for name in ("Fixture", "Alternate")
        ]))
        temporary.rename(root / "addons.json")
        server.serve_forever()


def check(root, origin):
    target = urlsplit(origin)
    assert target.scheme == "http" and target.hostname == "127.0.0.1"
    dsn = f"postgresql://nahhasio_fixture@localhost:25487/nahhasio_compose_fixture?host={root}"
    assert os.environ["DATABASE_URL"] == dsn and (root / "db" / "PG_VERSION").is_file()
    info_hash = (root / "addon-hash").read_text()

    def request(path, status, token=None, body=None, method=None, download=False):
        headers = {"Authorization": f"Bearer {token}"} if token else {}
        if download:
            headers["Prefer"] = "include=torrent-download"
        if body is not None:
            headers["Content-Type"] = "application/json"
        req = Request(origin + path, json.dumps(body).encode() if body is not None else None, headers, method=method)
        try:
            with urlopen(req, timeout=10) as response:
                actual, data = response.status, response.read()
        except HTTPError as error:
            actual, data = error.code, error.read()
        assert actual == status, (path, status, actual, data)
        for secret in (info_hash, SECRET, TRACKER, "private-source", "infoHash", "fileIndex", "magnet"):
            assert secret.encode() not in data
        return json.loads(data) if data else None

    def login(email):
        return request("/api/v1/auth/login", 200, body={"email": email, "password": "demo12345"})["token"]

    def sql(statement):
        subprocess.run(["psql", dsn, "-Xq", "-v", "ON_ERROR_STOP=1", "-c", statement], check=True)

    admin = login("admin@demo.local")
    other_session = login("admin@demo.local")
    restricted = login("friend@demo.local")
    work = request(f"/api/v1/works/{WORK}", 200, admin)
    installment = work["installments"][0]
    episode, other_episode = [item["id"] for item in installment["episodes"][:2]]
    payload = {"installmentId": installment["id"], "episodeId": episode}
    endpoint = f"/api/v1/works/{WORK}/torrent-sources"
    search = endpoint + "?" + urlencode(payload)
    request(search, 401)
    request(search, 403, restricted)
    request(endpoint, 401, body={**payload, "sourceId": "0" * 48})
    assert not (root / "addon-requests").exists(), "Unauthorized access contacted the provider"
    result = request(search, 200, admin)
    assert not result["partial"] and len(result["sources"]) == 2
    assert all(
        source["resolution"] == 1080 and source["audioTag"] == "dual-audio"
        and source["reportedLanguages"] == ["ja"] and source["englishInferred"]
        for source in result["sources"]
    ), result
    assert (root / "addon-requests").read_text().endswith("tt1234567:1:1.json\n")
    selection = {**payload, "sourceId": result["sources"][0]["id"]}
    request(endpoint, 204, admin, selection)
    request(endpoint, 403, restricted, selection)
    request(endpoint, 409, other_session, selection)
    request(endpoint, 409, admin, {**selection, "episodeId": other_episode})
    request(search.replace(episode, "00000000-0000-4000-8000-000000000001"), 404, admin)
    assert len((root / "addon-requests").read_text().splitlines()) == 2
    sql(f"UPDATE episodes SET number = 11 WHERE id = '{episode}'")
    request(endpoint, 409, admin, selection)
    sql(f"UPDATE titles SET playback_policy = 'files-only' WHERE id = '{WORK}'")
    request(search, 403, admin)
    request(endpoint, 403, admin, selection)
    sql(f"UPDATE titles SET playback_policy = 'torrents-allowed' WHERE id = '{WORK}'")
    (root / "provider-outage").touch()
    request(search, 503, admin)
    (root / "provider-outage").unlink()
    result = request(search, 200, admin)
    current = {**selection, "sourceId": result["sources"][0]["id"]}
    request(endpoint, 204, admin, current)
    request(endpoint, 409, admin, selection)

    start = endpoint.replace("torrent-sources", "torrent-playback")
    request(start, 403, restricted, current)
    lease = request(start, 200, admin, current)
    assert lease["stage"] == "preparing"
    playback = f"/api/v1/torrent-playback/{lease['id']}"
    request(playback, 404, other_session)
    request(start, 409, admin, current)
    download_start = endpoint.replace("torrent-sources", "torrent-download")
    request(download_start, 409, admin, current)
    download_choices = request(search, 200, admin, download=True)["sources"]
    assert "downloadKey" not in result["sources"][0]
    refreshed = request(search, 200, admin, download=True)["sources"]
    assert download_choices[0]["downloadKey"] == refreshed[0]["downloadKey"]
    download_choices = refreshed
    download = {**selection, "sourceId": download_choices[0]["id"]}
    download_lease = request(download_start, 200, admin, download)
    download_path = f"/api/v1/torrent-playback/{download_lease['id']}"
    request(download_start, 409, admin, download)
    request(download_path, 404, other_session)
    request(playback, 200, admin)
    for _ in range(75):
        state = request(download_path, 200, admin)
        if state["stage"] != "preparing":
            break
        time.sleep(0.25)
    assert state["stage"] == "ready", state
    with urlopen(Request(origin + download_path + "/content", headers={
        "Authorization": f"Bearer {admin}", "Range": "bytes=0-1023",
    }), timeout=20) as response:
        assert response.read() == (root / "library" / "motion.mp4").read_bytes()[:1024]
    request(download_path, 204, admin, method="DELETE")
    # Reopening the download creates a fresh engine. Its verified bytes must work
    # without any peer response, including when a playback lease is still open.
    seeder = int((root / "addon-seed-pid").read_text())
    os.kill(seeder, signal.SIGSTOP)
    try:
        rejoined = request(download_start, 200, admin, download)
        resumed_path = f"/api/v1/torrent-playback/{rejoined['id']}"
        for _ in range(32):
            state = request(resumed_path, 200, admin)
            if state["stage"] != "preparing":
                break
            time.sleep(0.25)
        assert state["stage"] == "ready", state
        with urlopen(Request(origin + resumed_path + "/content", headers={
            "Authorization": f"Bearer {admin}", "Range": "bytes=0-1023",
        }), timeout=8) as response:
            assert response.read() == (root / "library" / "motion.mp4").read_bytes()[:1024]
        request(resumed_path, 204, admin, method="DELETE")
    finally:
        os.kill(seeder, signal.SIGCONT)
    request(playback, 200, admin)
    for _ in range(60):
        state = request(playback, 200, admin)
        if state["stage"] != "preparing":
            break
        time.sleep(0.25)
    assert state["stage"] == "ready", state
    expected = (root / "library" / "motion.mp4").read_bytes()
    assert state["sizeBytes"] == len(expected)
    for start_at in (0, len(expected) - 1024, 4096):
        end_at = start_at + 1023
        with urlopen(Request(origin + playback + "/content", headers={
            "Authorization": f"Bearer {admin}", "Range": f"bytes={start_at}-{end_at}",
        }), timeout=20) as response:
            assert response.status == 206
            assert response.headers["Content-Range"] == f"bytes {start_at}-{end_at}/{len(expected)}"
            assert response.read() == expected[start_at:end_at + 1]
    with urlopen(Request(origin + playback, headers={"Authorization": f"Bearer {admin}"}, method="PUT")) as response:
        assert response.status == 200 and json.load(response)["stage"] == "ready"
    sql(f"UPDATE titles SET playback_policy = 'files-only' WHERE id = '{WORK}'")
    try:
        urlopen(Request(origin + playback + "/content", headers={"Authorization": f"Bearer {admin}"}))
    except HTTPError as error:
        assert error.code in (403, 404, 410)
    else:
        raise AssertionError("Revoked playback still served bytes")
    for _ in range(50):
        if not list((root / "torrent-cache").glob("playback-*")):
            break
        time.sleep(0.1)
    assert not list((root / "torrent-cache").glob("playback-*")), "Revoked lease retained payload"
    sql(f"UPDATE titles SET playback_policy = 'torrents-allowed' WHERE id = '{WORK}'")

    unavailable = root / "unavailable-peers"
    unavailable.touch()
    result = request(search, 200, admin)
    delayed = {**selection, "sourceId": result["sources"][0]["id"]}
    lease = request(start, 200, admin, delayed)
    playback = f"/api/v1/torrent-playback/{lease['id']}"
    request(playback, 204, admin, method="DELETE")
    request(playback, 404, admin)
    lease = request(start, 200, admin, delayed)
    playback = f"/api/v1/torrent-playback/{lease['id']}"
    for _ in range(58):
        state = request(playback, 200, admin)
        if state["stage"] != "preparing":
            break
        time.sleep(0.5)
    assert state["stage"] == "failed" and state["error"] == "peers_unavailable", state
    request(playback, 204, admin, method="DELETE")
    unavailable.unlink()
    result = request(search, 200, admin)
    current["sourceId"] = result["sources"][0]["id"]
    request("/api/v1/auth/logout", 204, admin, {})
    request(endpoint, 401, admin, current)
    sql(f"UPDATE episodes SET number = 1 WHERE id = '{episode}'")
    for secret in (info_hash, SECRET, TRACKER):
        assert secret not in (root / "server.log").read_text()
    print("Torrent API: independent slots, cached ranges without peers, authorization, stale mapping, outage/retry, seek, renewal, cancellation and revocation passed")


def public_addon(root):
    # WebTorrent's published CC-licensed Big Buck Bunny torrent. Select the MP4,
    # not the adjacent caption or poster. Do not supply web seeds or a local peer.
    # https://webtorrent.io/free-torrents
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def do_GET(self):
            if self.path != f"/{SECRET}/stream/series/tt1234567:1:2.json":
                self.send_error(404)
                return
            body = json.dumps({"streams": [{
                "infoHash": "dd8255ecdc7ca55fb0bbf81323d87062db1f6d1c",
                "fileIdx": 1,
                "name": "Big Buck Bunny",
                "sources": ["tracker:udp://tracker.opentrackr.org:1337"],
            }]}).encode()
            self.send_response(200)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

    with HTTPServer(("127.0.0.1", 0), Handler) as server:
        temporary = root / "addons.tmp"
        temporary.write_text(json.dumps([{
            "name": "Public test", "url": f"http://127.0.0.1:{server.server_port}", "config": SECRET,
        }]))
        temporary.rename(root / "addons.json")
        server.serve_forever()


if __name__ == "__main__":
    root = Path(sys.argv[2])
    if sys.argv[1] == "addon":
        addon(root, sys.argv[3])
    elif sys.argv[1] == "public-addon":
        public_addon(root)
    elif sys.argv[1] == "check":
        check(root, sys.argv[3])
