"""Exercise the Rune desktop journey against the disposable Watch server."""

import json
import os
from pathlib import Path
import subprocess
import sys


binary, root, origin = sys.argv[1:]
root = Path(root)
config = root / "rune-config"
env = dict(os.environ, XDG_CONFIG_HOME=str(config))


def check(name, actions, expected):
    events = []
    for kind, value in actions:
        at = (events[-1]["t"] if events else 0.0) + 0.2
        if kind == "type":
            events.append({"t": at, "type": "type", "text": value, "every": 0.001})
        elif kind == "wait":
            events.append({"t": at, "type": "wait", "key": value, "wait_s": 8})
        else:
            events.append({"t": at, "type": "tap", "key": value})
    script = root / f"{name}.script.json"
    script.write_text(json.dumps(events))
    tree = root / f"{name}.tree.json"
    result = subprocess.run(
        [
            binary, "--size", "880x950", "--script", script, "--tree", tree,
            "--settle",
        ],
        env=env, capture_output=True, text=True, timeout=60,
    )
    if result.returncode != 0 or not tree.exists() or expected not in tree.read_text():
        nodes = json.loads(tree.read_text())["elements"] if tree.exists() else []
        status = [
            (node.get("key"), node.get("text"), node.get("label"))
            for node in nodes
            if "watch-error" in (node.get("path") or "")
        ]
        raise AssertionError(f"{name}: {status}\n{result.stderr}")
    return json.loads(tree.read_text())


def probe(address, ca=True):
    events = [("tap", "server-address"), ("type", address)]
    if ca:
        events += [("tap", "server-ca"), ("type", str(root / "ca.pem"))]
    return events + [("tap", "check-connection")]


check("reject-untrusted-root", probe(origin, ca=False) + [("wait", "watch-error")], "تعذّر الاتصال")
check(
    "reject-wrong-hostname",
    probe(origin.replace("127.0.0.1", "localhost")) + [("wait", "watch-error")],
    "تعذّر الاتصال",
)
work = "work-97100000-0000-4000-8000-000000000001"
season = "installment-97200000-0000-4000-8000-000000000001"
sign_in = [
    ("wait", "sign-in"),
    ("tap", "account-email"), ("type", "admin@demo.local"),
    ("tap", "account-password"), ("type", "demo12345"), ("tap", "sign-in"),
    ("wait", "home-page"),
]
catalog = [
    ("tap", "browse"), ("wait", "browse-page"),
    ("tap", "catalog-search"), ("type", "القمر"), ("tap", "search"),
    ("wait", "search-results"),
    ("wait", work), ("tap", work), ("wait", season), ("tap", season),
]
enroll = probe(origin) + [("wait", "server-found"), ("tap", "enroll")]
tree = check("enroll-sign-in-and-view", enroll + sign_in + catalog, "رحلة القمر")
episode = next(node["key"] for node in tree["elements"] if (node.get("key") or "").startswith("episode-"))
check(
    "reopen-and-view-episode",
    sign_in + catalog + [
        ("tap", episode), ("wait", "episode-details"),
        ("tap", "mark-watched"), ("wait", "unwatch"),
        ("tap", "unwatch"), ("wait", "mark-watched"),
        ("tap", "favorite"), ("wait", "unfavorite"),
        ("tap", "browse"), ("wait", "browse-page"),
        ("tap", "filter-favorites"), ("wait", "browse-page"),
        ("tap", work), ("wait", "unfavorite"),
        ("tap", "unfavorite"), ("wait", "favorite"),
    ],
    "إضافة إلى المفضلة",
)
check(
    "account-and-sign-out",
    sign_in + [
        ("tap", "account"), ("wait", "sign-out"),
        ("tap", "sign-out"), ("wait", "sign-in"),
    ],
    "تسجيل الدخول",
)
saved = config / "nahhas-watch" / "server.json"
playback_mode = os.getenv("NAHHAS_NATIVE_PLAYBACK")
if playback_mode in ("1", "torrent"):
    from playback import exercise
    exercise(binary, root, env, sign_in, catalog, tree, torrent_only=playback_mode == "torrent")
enrollment = json.loads(saved.read_text())
assert set(enrollment) == {"origin", "server_id", "ca_der"}
assert enrollment["ca_der"]
enrollment["server_id"] = "97900000-0000-4000-8000-000000000099"
saved.write_text(json.dumps(enrollment))
check("reject-changed-identity", [("wait", "watch-error")], "تغيّرت هوية الخادم")
print("Rune: trusted HTTPS, hostname/CA rejection, enrollment and UUID recheck, sign-in, Home, Browse, Arabic Search, Work, season/episode details, watched state, favorites filter, profile and sign-out passed.")
