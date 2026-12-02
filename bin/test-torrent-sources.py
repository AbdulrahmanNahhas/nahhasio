#!/usr/bin/env python3
"""Loopback-only torrent source API acceptance, invoked by test-compose-viewer."""
import json
import os
from pathlib import Path
import subprocess
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.error import HTTPError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen

WORK = "97100000-0000-4000-8000-000000000001"
HASH = "a" * 40
SECRET = "fixture-addon-credential"
TRACKER = "https://example.invalid/fixture-tracker"


def addon(root):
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
            streams = [
                {"infoHash": HASH, "fileIdx": 3, "name": SECRET, "title": TRACKER, "sources": [f"tracker:{TRACKER}"]},
                {"url": "https://example.invalid/private-source"},
            ]
            body = json.dumps({"streams": streams}).encode()
            self.send_response(200)
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

    with HTTPServer(("127.0.0.1", 0), Handler) as server:
        temporary = root / "addons.tmp"
        temporary.write_text(json.dumps([{
            "name": "Fixture", "url": f"http://127.0.0.1:{server.server_port}", "config": SECRET,
        }]))
        temporary.rename(root / "addons.json")
        server.serve_forever()


def check(root, origin):
    target = urlsplit(origin)
    assert target.scheme == "http" and target.hostname == "127.0.0.1"
    dsn = f"postgresql://nahhasio_fixture@localhost:25487/nahhasio_compose_fixture?host={root}"
    assert os.environ["DATABASE_URL"] == dsn and (root / "db" / "PG_VERSION").is_file()

    def request(path, status, token=None, body=None):
        headers = {"Authorization": f"Bearer {token}"} if token else {}
        if body is not None:
            headers["Content-Type"] = "application/json"
        req = Request(origin + path, json.dumps(body).encode() if body is not None else None, headers)
        try:
            with urlopen(req, timeout=10) as response:
                actual, data = response.status, response.read()
        except HTTPError as error:
            actual, data = error.code, error.read()
        assert actual == status, (path, status, actual, data)
        for secret in (HASH, SECRET, TRACKER, "private-source", "infoHash", "fileIndex", "magnet"):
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
    assert not result["partial"] and len(result["sources"]) == 1
    assert (root / "addon-requests").read_text().endswith("tt1234567:1:1.json\n")
    selection = {**payload, "sourceId": result["sources"][0]["id"]}
    request(endpoint, 204, admin, selection)
    request(endpoint, 403, restricted, selection)
    request(endpoint, 409, other_session, selection)
    request(endpoint, 409, admin, {**selection, "episodeId": other_episode})
    request(search.replace(episode, "00000000-0000-4000-8000-000000000001"), 404, admin)
    assert len((root / "addon-requests").read_text().splitlines()) == 1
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
    request(endpoint, 204, admin, {**selection, "sourceId": result["sources"][0]["id"]})
    request(endpoint, 409, admin, selection)
    request("/api/v1/auth/logout", 204, admin, {})
    request(endpoint, 401, admin, {**selection, "sourceId": result["sources"][0]["id"]})
    sql(f"UPDATE episodes SET number = 1 WHERE id = '{episode}'")
    for secret in (HASH, SECRET, TRACKER):
        assert secret not in (root / "server.log").read_text()
    print("Torrent source API: authorization, scope, remapping, files-only, redaction and retry passed")


if __name__ == "__main__":
    root = Path(sys.argv[2])
    if sys.argv[1] == "addon":
        addon(root)
    elif sys.argv[1] == "check":
        check(root, sys.argv[3])
