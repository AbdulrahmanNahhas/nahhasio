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


def check(name, actions, expected, *, size="900x880", required=(), absent=(), scene=None):
    events = []
    for kind, value in actions:
        at = (events[-1]["t"] if events else 0.0) + 0.2
        if kind == "type":
            events.append({"t": at, "type": "type", "text": value, "every": 0.001})
        elif kind == "wait":
            # Allow the client's full HTTP timeout during password updates on debug servers.
            events.append({"t": at, "type": "wait", "key": value, "wait_s": 18 if value == "password-changed" else 8})
        elif kind == "key":
            events.append({"t": at, "type": "key", "name": value})
        elif kind == "shortcut":
            events.append({"t": at, "type": "key", "name": value, "ctrl": True, "cmd": True})
        elif kind == "move":
            events.append({"t": at, "type": "move", "key": value})
        elif kind == "hold":
            events.append({"t": at, "type": "tap", "key": value, "hold": 0.65})
            # The next script step must run after the held pointer has lifted.
            at += 0.65
            events.append({"t": at, "type": "mark", "name": f"held-{value}"})
        elif kind == "secondary-click":
            events.append({"t": at, "type": kind, "key": value})
        elif kind == "focus":
            events.append({"t": at, "focus_key": value})
        elif kind == "scroll":
            key, distance = value
            events.append({"t": at, "type": "scroll", "key": key, "dy": distance, "dur": 0.2})
        else:
            events.append({"t": at, "type": "tap", "key": value})
    script = root / f"{name}.script.json"
    script.write_text(json.dumps(events))
    tree = root / f"{name}.tree.json"
    flags = ["--scene", scene] if scene else []
    captures = os.getenv("NAHHAS_RUNE_VIEWER_CAPTURES")
    if captures:
        flags += ["--snap", str(Path(captures) / f"{name}.png")]
    result = subprocess.run(
        [
            binary, "--size", size, "--script", script, "--tree", tree,
            "--settle", *flags,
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
    snapshot = json.loads(tree.read_text())
    keys = {node.get("key") for node in snapshot["elements"]}
    assert set(required) <= keys and not keys.intersection(absent), (name, required, absent, keys)
    if captures:
        (Path(captures) / f"{name}.tree.json").write_text(tree.read_text())
    return snapshot


def probe(address, ca=True):
    events = [("tap", "server-address"), ("type", address)]
    if ca:
        events += [("tap", "connection-options"), ("tap", "server-ca"), ("type", str(root / "ca.pem"))]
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
    ("tap", "account-password"), ("type", "demo12345"), ("key", "Enter"),
    ("wait", "home-page"),
]
show_sidebar = [("shortcut", "b"), ("wait", "browse")]
desktop_sign_in = sign_in + show_sidebar
catalog = [
    ("tap", "browse"), ("wait", "browse-page"),
    ("tap", "catalog-search"), ("type", "القمر"), ("tap", "search"),
    ("wait", "search-results"),
    ("wait", work), ("tap", work), ("wait", season), ("tap", season),
]
enroll = probe(origin) + [("wait", "server-found"), ("tap", "enroll")]
tree = check("enroll-sign-in-and-view", enroll + desktop_sign_in + catalog, "رحلة القمر")
episode = next(node["key"] for node in tree["elements"] if (node.get("key") or "").startswith("episode-"))
check(
    "wide-home-cards",
    sign_in,
    "أعمال مختارة",
    required=("home-page", "featured", work),
    absent=("toolbar", "appearance", "sidebar-titlebar"),
    scene="arabic-dark",
)
check(
    "wide-work-card-preview",
    desktop_sign_in + [
        ("tap", "browse"), ("wait", work), ("secondary-click", work),
        ("wait", "preview-open"),
    ],
    "افتح العمل",
    required=("card-preview-details", "art-space"),
    absent=("work-page",),
    scene="arabic-dark",
)
check(
    "episode-hold-opens-preview-only",
    desktop_sign_in + catalog + [("hold", episode), ("wait", "preview-open")],
    "اعرض تفاصيل المشاهدة",
    required=("work-page", "card-preview-details", "art-space"),
    absent=("episode-details",),
    scene="arabic-light",
)
entity = "entity-97600000-0000-4000-8000-000000000002"
check(
    "compact-person-preview",
    sign_in + [
        ("tap", "navigation-toggle"), ("wait", "viewer-nav"),
        ("tap", "people"), ("wait", entity), ("focus", entity),
        ("key", "ContextMenu"), ("wait", "preview-open"),
    ],
    "ريم سليم",
    required=("people-page", "card-preview-details", "art-space"),
    size="360x800",
    scene="arabic-light",
)
studio = "entity-97600000-0000-4000-8000-000000000001"
check(
    "studio-card-opens-filtered-works",
    desktop_sign_in + [
        ("tap", "studios"), ("wait", studio), ("tap", studio),
        ("wait", "browse-page"), ("wait", work),
    ],
    "استوديو مدار",
    required=(work, "page-back"),
    absent=("work-97100000-0000-4000-8000-000000000002",),
)
hidden = check("home-sidebar-hidden", desktop_sign_in + [("shortcut", "b")],
               "home-page", absent=("sidebar-peek-panel", "viewer-nav"))
hover = check("home-sidebar-hover", sign_in + [("move", "sidebar-peek-edge"),
              ("wait", "sidebar-peek-panel"), ("move", "browse")],
              "تصفّح المكتبة", required=("sidebar-peek-panel", "sidebar-brand"))
assert next(n["rect"] for n in hidden["elements"] if n.get("key") == "main-pane") == next(
    n["rect"] for n in hover["elements"] if n.get("key") == "main-pane"
)
check("home-sidebar-pointer-leave", sign_in + [("move", "sidebar-peek-edge"),
      ("wait", "sidebar-peek-panel"), ("move", "main-pane")],
      "home-page", absent=("sidebar-peek-panel",))
check("home-sidebar-hover-navigation", sign_in + [("move", "sidebar-peek-edge"),
      ("wait", "sidebar-peek-panel"), ("tap", "watch-nav"), ("wait", "watch-nav-page")],
      "watch-nav-page", absent=("sidebar-peek-panel",))
check(
    "reopen-and-view-episode",
    desktop_sign_in + catalog + [
        ("tap", episode), ("wait", "episode-details"),
        ("tap", "mark-watched"), ("wait", "unwatch"),
        ("tap", "unwatch"), ("wait", "mark-watched"),
        ("focus", "favorite"), ("key", "Enter"), ("wait", "unfavorite"),
        ("tap", "browse"), ("wait", "browse-page"),
        ("tap", "filter-favorites"), ("wait", "catalog-results-favorites"),
        ("tap", work), ("wait", "work-page"), ("wait", "unfavorite"),
        ("tap", "unfavorite"), ("wait", "favorite"),
    ],
    "إضافة إلى المفضلة",
)
check(
    "account-and-sign-out",
    desktop_sign_in + [
        ("tap", "account"), ("wait", "sign-out"),
        ("tap", "sign-out"), ("wait", "cancel-settings-action"), ("key", "Escape"),
        ("tap", "sign-out"), ("tap", "confirm-settings-action"), ("wait", "sign-in"),
    ],
    "تسجيل الدخول",
)
tree_sidebar = check(
    "rtl-sidebar-and-child-route",
    desktop_sign_in + [
        ("tap", "library"), ("wait", "library-page"),
        ("tap", "open-collections"), ("wait", "collections-page"),
        ("tap", "page-back"), ("wait", "library-page"),
        ("tap", "search-nav"), ("wait", "catalog-search"),
        ("tap", "settings"), ("wait", "settings-page"),
        ("tap", "open-torrent-addons"), ("wait", "torrent-addons-page"),
    ],
    "إضافات التورنت",
    required=("sidebar", "page-back", "torrent-addons-page"),
    scene="arabic-dark",
)
boxes = {node["key"]: node["rect"] for node in tree_sidebar["elements"] if "key" in node}
assert boxes["sidebar"][0] > boxes["main-pane"][0], (boxes["sidebar"], boxes["main-pane"])
assert "sidebar-titlebar" not in boxes
admin_settings = check(
    "wide-admin-settings",
    desktop_sign_in + [
        ("tap", "settings"), ("wait", "settings-page"),
        ("tap", "open-server-health"), ("wait", "server-health-page"),
        ("tap", "page-back"), ("wait", "settings-page"),
        ("move", "open-server-health"),
    ],
    "إدارة الخادم",
    required=("settings-account", "settings-appearance", "settings-connection", "open-torrent-addons"),
    scene="arabic-dark",
)
assert admin_settings["pointer"]["cursor"] == "pointer", admin_settings["pointer"]
member_sign_in = [
    (kind, "friend@demo.local" if value == "admin@demo.local" else value)
    for kind, value in sign_in
]
check(
    "compact-member-navigation",
    member_sign_in + [
        ("tap", "navigation-toggle"), ("wait", "viewer-nav"),
        ("tap", "watch-nav"), ("wait", "watch-nav-page"),
        ("tap", "open-episodes"), ("wait", "episodes-page"),
        ("tap", "page-back"), ("wait", "watch-nav-page"),
        ("tap", "navigation-toggle"), ("wait", "viewer-nav"),
    ],
    "المشاهدة",
    size="360x800",
    required=("navigation-toggle", "viewer-nav", "watch-nav-page"),
    absent=("sidebar", "admin"),
)
check(
    "compact-member-settings",
    member_sign_in + [
        ("tap", "navigation-toggle"), ("wait", "viewer-nav"), ("tap", "settings"),
        ("wait", "settings-page"),
    ],
    "اتصال المكتبة",
    size="360x800",
    absent=("server-settings", "open-torrent-addons"),
    scene="arabic-light",
)
check(
    "settings-connection-and-switch",
    member_sign_in + show_sidebar + [
        ("tap", "settings"), ("wait", "settings-page"),
        ("scroll", ("page-viewport-settings", -620)),
        ("tap", "settings-check-connection"), ("wait", "connection-verified"),
        ("tap", "switch-server"), ("tap", "confirm-settings-action"),
        ("wait", "connection-card"), ("tap", "cancel-server-change"), ("wait", "sign-in"),
    ],
    "تسجيل الدخول",
    scene="arabic-light",
)

light_settings = check(
    "settings-set-light-appearance",
    member_sign_in + show_sidebar + [("tap", "settings"), ("wait", "settings-page"), ("tap", "light")],
    "مظهر التطبيق",
    scene="arabic-dark",
)
light_reopened = check("appearance-restored-on-restart", [("wait", "sign-in")], "المظهر الداكن")


def watch_background(tree):
    return next(node["fill"] for node in tree["elements"] if node.get("key") == "watch")


assert watch_background(light_settings) == watch_background(light_reopened)
assert watch_background(light_settings) != watch_background(admin_settings)


def password_form(current, replacement):
    return [
        ("tap", "open-password"), ("wait", "password-page"),
        ("tap", "current-password"), ("type", current),
        ("tap", "new-password"), ("type", replacement),
        ("tap", "confirm-password"), ("type", replacement),
        ("tap", "save-password"),
    ]


check(
    "settings-password",
    member_sign_in + show_sidebar + [("tap", "settings"), ("wait", "settings-page")]
    + password_form("demo12345", "fixture-replacement")
    + [("wait", "password-changed")],
    "تمّ تحديث كلمة المرور",
)
updated_member_sign_in = [
    (kind, "fixture-replacement" if value == "demo12345" else value)
    for kind, value in member_sign_in
]
check("sign-in-with-new-password", updated_member_sign_in, "home-page")
saved = config / "nahhas-watch" / "server.json"
playback_mode = os.getenv("NAHHAS_NATIVE_PLAYBACK")
if playback_mode in ("1", "torrent"):
    from playback import exercise
    exercise(binary, root, env, desktop_sign_in, catalog, tree, torrent_only=playback_mode == "torrent")
enrollment = json.loads(saved.read_text())
assert set(enrollment) == {"origin", "server_id", "ca_der"}
assert enrollment["ca_der"]
enrollment["server_id"] = "97900000-0000-4000-8000-000000000099"
saved.write_text(json.dumps(enrollment))
check("reject-changed-identity", [("wait", "watch-error")], "تغيّرت هوية الخادم")
print("Rune: enrollment and trust checks, keyboard sign-in, catalog and watched/favorite state, RTL and compact navigation, profile, sign-out, and Settings passed.")
