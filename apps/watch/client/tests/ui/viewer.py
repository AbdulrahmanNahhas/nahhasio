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
        elif kind == "magnify":
            events.append({"t": at, "type": "magnify", "key": "home-page", "delta": value})
        elif kind == "move":
            events.append({"t": at, "type": "move", "key": value})
        elif kind == "advance":
            events.append({"t": at + value, "type": "mark", "name": "clock-advanced"})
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


entry_setup = check(
    "entry-add-library-wide",
    [("wait", "connection-card")],
    "أضف مكتبة المشاهدة",
    size="1200x800",
    scene="arabic-dark",
    required=("entry-brand", "server-address", "pick-local-video", "appearance"),
    absent=("certificate-fields",),
)
entry_boxes = {node["key"]: node["rect"] for node in entry_setup["elements"] if "key" in node}
assert entry_boxes["entry-brand"][0] > 1000 and entry_boxes["entry-brand"][1] < 50, entry_boxes
assert abs(entry_boxes["entry-panel"][0] + entry_boxes["entry-panel"][2] / 2 - 600) < 2, entry_boxes
check(
    "entry-certificate-compact",
    [("wait", "connection-card"), ("tap", "connection-options")],
    "ملف شهادة الجذر",
    size="360x640",
    scene="arabic-light",
    required=("certificate-fields", "server-ca", "pick-ca"),
)
check("reject-untrusted-root", probe(origin, ca=False) + [("wait", "watch-error")], "تعذّر الاتصال")
check(
    "reject-wrong-hostname",
    probe(origin.replace("127.0.0.1", "localhost")) + [("wait", "watch-error")],
    "تعذّر الاتصال",
)
work = "work-97100000-0000-4000-8000-000000000001"
work_viewport = f"page-viewport-{work}"
season = "installment-97200000-0000-4000-8000-000000000001"
sign_in = [
    ("wait", "other-account"), ("tap", "other-account"),
    ("wait", "sign-in"),
    ("tap", "account-email"), ("type", "admin@demo.local"),
    ("tap", "account-password"), ("type", "demo12345"), ("key", "Enter"),
    ("wait", "home-page"),
]
resume_sign_in = [
    (kind, "resume@demo.local" if value == "admin@demo.local" else value)
    for kind, value in sign_in
]
show_sidebar = [("shortcut", "b"), ("wait", "browse")]
open_drawer = [("tap", "navigation-toggle"), ("wait", "viewer-nav")]
desktop_sign_in = sign_in + show_sidebar
open_catalog = [("tap", "browse"), ("wait", "all-works"), ("tap", "all-works")]
catalog = [
    *open_catalog, ("wait", "browse-page"),
    ("tap", "catalog-search"), ("type", "القمر"), ("advance", 0.4),
    ("wait", "search-results"),
    ("wait", work), ("tap", work), ("wait", season), ("tap", season),
]
enroll = probe(origin) + [("wait", "server-found"), ("tap", "enroll")]
tree = check("enroll-sign-in-and-view", enroll + desktop_sign_in + catalog, "رحلة القمر")
member_key = "member-97000000-0000-4000-8000-000000000001"
check(
    "family-browse-index",
    sign_in + open_drawer + [("tap", "browse"), ("wait", member_key)],
    "العائلة", size="360x800", scene="arabic-light",
    required=("navigation-toggle", "all-works", "planets", "studios", "people", "awards", "trailers",
              *(f"library-{i}" for i in range(1, 8))),
    absent=("primary-tabs", "toolbar", "global-search", "viewer-search", "catalog-search"),
)
check(
    "family-avatar-profile-and-back",
    desktop_sign_in + [("tap", "browse"), ("wait", member_key), ("tap", member_key),
                       ("wait", "profile-favorites"), ("tap", "page-back"), ("wait", member_key)],
    "مكتبة الأعمال", required=("browse-landing", "library-7"),
)
browse_wide = check(
    "browse-posters-wide",
    sign_in + show_sidebar + [
        ("tap", "browse"), ("wait", "all-works-preview"), ("move", "all-works"),
        ("advance", 0.3),
    ],
    "مكتبة الأعمال",
    size="1400x960", scene="arabic-dark",
    required=("family-members", "global-search", "all-works-preview", "trailers"),
    absent=("viewer-search",),
)
all_works = next(node for node in browse_wide["elements"] if node.get("key") == "all-works")
preview = next(node for node in browse_wide["elements"] if node.get("key") == "all-works-preview")
posters = [node["rect"] for node in browse_wide["elements"]
           if node.get("key") in ("poster-0", "poster-1", "poster-2")
           and node["path"].startswith(all_works["path"] + "/")]
left, top, width, _ = all_works["rect"]
stage = next(node for node in browse_wide["elements"]
             if node.get("key") == "poster-stage" and node["path"].startswith(all_works["path"] + "/"))
assert len(posters) == 3 and len({round(p[0]) for p in posters}) == 3, posters
assert all(top <= p[1] + p[3] / 2 <= top + stage["rect"][3] for p in posters), posters
assert left <= preview["rect"][0] <= left + width and preview["rect"][1] < top + 10
check(
    "browse-poster-preview",
    desktop_sign_in + [
        ("tap", "browse"), ("wait", "all-works-preview"), ("hold", "all-works"),
        ("wait", "library-preview-dialog"),
    ],
    "library-preview-97100000-0000-4000-8000-000000000001",
    required=("library-preview-dialog",),
)
check(
    "compact-sidebar",
    sign_in + open_drawer,
    "متصل بالمكتبة",
    size="360x640",
    scene="arabic-light",
    required=("sidebar-brand", "global-search", "primary-navigation", "library-navigation",
              "navigation-close", "sidebar-switch-account"),
    absent=("toolbar", "primary-tabs", "card-lab"),
)
check(
    "global-search-compact",
    sign_in + open_drawer + [
        ("tap", "account"), ("wait", "account-page"),
    ] + open_drawer + [
        ("tap", "global-search"), ("wait", "palette-query"),
        ("type", "Reem Sa"), ("wait", "palette-person-97600000-0000-4000-8000-000000000002"),
    ],
    "ريم سليم",
    size="360x800", scene="arabic-dark",
    required=("account-page", "search-palette-dialog", "palette-full-results"),
)
check(
    "global-search-keyboard-and-history",
    desktop_sign_in + [
        ("shortcut", "k"), ("wait", "palette-query"), ("type", "موسم الربيع"),
        ("wait", "palette-season-97200000-0000-4000-8000-000000000006"),
        ("key", "Down"), ("key", "Enter"),
        ("wait", "installment-97200000-0000-4000-8000-000000000006"),
        ("shortcut", "k"), ("wait", "palette-recent-0"),
        ("key", "Down"), ("key", "Enter"),
        ("wait", "palette-season-97200000-0000-4000-8000-000000000006"),
        ("key", "Escape"),
    ],
    "موسم الربيع التجريبي",
    absent=("search-palette-dialog",),
)
search_return = check(
    "global-search-results-and-back",
    desktop_sign_in + [
        ("shortcut", "k"), ("wait", "palette-query"), ("type", "اسفار الى القمر 2"),
        ("wait", "palette-work-97100000-0000-4000-8000-000000000001"),
        ("shortcut", "Enter"), ("wait", "search-page"),
        ("tap", "result-work-97100000-0000-4000-8000-000000000001"),
        ("wait", "work-page"), ("wait", "page-back"), ("key", "Escape"), ("wait", "search-page"),
    ],
    "نتائج البحث",
    scene="arabic-light",
    required=("result-work-97100000-0000-4000-8000-000000000001", "global-search"),
)
assert any(node.get("key") == "result-work-97100000-0000-4000-8000-000000000001"
           and node.get("focused") for node in search_return["elements"]), "Back must restore result focus"
palette_return = check(
    "global-search-escape-restores-focus",
    desktop_sign_in + [
        ("tap", "settings"), ("wait", "settings-page"),
        ("focus", "open-server-health"), ("shortcut", "k"), ("wait", "palette-query"),
        ("key", "Escape"),
    ],
    "إدارة الخادم",
    size="1400x900", scene="arabic-light",
    absent=("search-palette-dialog",),
)
assert any(node.get("key") == "open-server-health" and node.get("focused")
           for node in palette_return["elements"]), "Escape must restore focus to the original page"
check(
    "browse-trailers",
    desktop_sign_in + [
        ("tap", "browse"), ("wait", "trailers"), ("focus", "trailers"), ("key", "Enter"),
        ("wait", "trailers-page"),
    ],
    "شارة رحلة اختبار",
    required=("global-search",),
)
remembered_admin = "entry-account-97000000-0000-4000-8000-000000000001"
chooser = check(
    "remembered-account-chooser",
    [("wait", "account-chooser")],
    "حساب آخر",
    size="1200x760",
    scene="arabic-dark",
    required=(remembered_admin, "other-account", "pick-local-video", "appearance", "change-server"),
    absent=("account-password",),
)
check(
    "sidebar-switch-account",
    desktop_sign_in + [
        ("tap", "sidebar-switch-account"), ("wait", "settings-confirmation-dialog"),
        ("tap", "confirm-settings-action"), ("wait", "account-chooser"),
    ],
    "من يشاهد؟",
    required=(remembered_admin, "other-account"),
    absent=("viewer-nav",),
)
server_button = next(node for node in chooser["elements"] if node.get("key") == "change-server")
assert origin in server_button["label"] and server_button["rect"][1] > 690, server_button
check(
    "entry-change-server-and-return",
    [("wait", "account-chooser"), ("tap", "change-server"), ("wait", "connection-card"),
     ("tap", "cancel-server-change"), ("wait", "account-chooser")],
    "من يشاهد؟",
    required=(remembered_admin, "entry-brand", "change-server"),
    absent=("server-address",),
    size="360x640",
    scene="arabic-light",
)
check(
    "remembered-account-sign-in",
    [("wait", remembered_admin), ("tap", remembered_admin), ("wait", "account-password"),
     ("tap", "account-password"), ("type", "demo12345"), ("key", "Enter"), ("wait", "home-page")],
    "home-page",
)
episode = next(node["key"] for node in tree["elements"] if (node.get("key") or "").startswith("episode-"))
home_movie = "release-97200000-0000-4000-8000-000000000004"
live_movie = "release-97200000-0000-4000-8000-000000000008"
upcoming_event = "home-upcoming-97200000-0000-4000-8000-000000000006"
family_event = "home-comment-97700000-0000-4000-8000-000000000020"
home_tree = check(
    "wide-home-cards",
    sign_in + [("wait", upcoming_event)],
    "أفلام صدرت حديثًا",
    required=("home-page", "recent", "latest-releases", "latest-added", "picks",
              "episode-duration", "work-watch-edge", "family-activity", "upcoming",
              family_event, home_movie, live_movie),
    absent=("appearance", "sidebar-titlebar", "home-hero", "home-calendar", "work-score",
            "home-planets", "home-studios", "home-people", "winners", "home-card-display",
            f"release-{season.removeprefix('installment-')}"),
    scene="arabic-dark",
    size="1560x900",
)
home_boxes = {node["key"]: node["rect"] for node in home_tree["elements"] if "key" in node}
assert home_boxes["filmstrip-latest-releases"][2] > 1010, home_boxes["filmstrip-latest-releases"]
section_y = [home_boxes[key][1] for key in
             ("resume", "latest-releases", "recent", "home-activity", "picks", "latest-added")]
assert section_y == sorted(section_y), section_y
assert home_boxes["family-activity"][0] > home_boxes["upcoming"][0]
assert abs(home_boxes["family-activity"][1] - home_boxes["upcoming"][1]) < 2
assert home_boxes["main-pane"][0] >= 5 and home_boxes["main-pane"][1] >= 5, home_boxes["main-pane"]
hidden_tree = check(
    "home-sidebar-hidden",
    desktop_sign_in + [("shortcut", "b"), ("magnify", 0.10), ("shortcut", "-"), ("shortcut", "="),
                       ("wait", "filmstrip-latest-releases")],
    "أفلام صدرت حديثًا",
    required=("home-page",),
    absent=("toolbar", "primary-tabs"),
    scene="arabic-dark",
    size="1560x900",
)
hidden_boxes = {node["key"]: node["rect"] for node in hidden_tree["elements"] if "key" in node}
assert hidden_boxes["sidebar"][2] < 2, hidden_boxes["sidebar"]
hover_tree = check(
    "home-sidebar-hover",
    sign_in + [("move", "watch-sidebar-hover-edge"), ("move", "browse")],
    "تصفّح المكتبة",
    required=("sidebar-peek-panel", "sidebar-brand", "home-page", "primary-navigation", "library-navigation",
              "sidebar-connection", "sidebar-switch-account", "global-search"),
    absent=("toolbar", "primary-tabs", "card-lab"),
    scene="arabic-light",
    size="1560x900",
)
hover_boxes = {node["key"]: node["rect"] for node in hover_tree["elements"] if "key" in node}
assert hover_boxes["viewer-nav"][2] > 180, hover_boxes["viewer-nav"]
assert hover_boxes["viewer-nav"][0] > 1200, hover_boxes["viewer-nav"]
assert hover_boxes["main-pane"] == home_boxes["main-pane"], hover_boxes["main-pane"]
assert hover_boxes["sidebar-brand"][1] < hover_boxes["global-search"][1] < hover_boxes["browse"][1]
assert hover_boxes["account"][1] < hover_boxes["calendar"][1] < hover_boxes["sidebar-switch-account"][1]
left_tree = check(
    "home-sidebar-pointer-leave",
    sign_in + [("move", "watch-sidebar-hover-edge"), ("move", "main-pane"),
               ("wait", "filmstrip-latest-releases")],
    "أفلام صدرت حديثًا",
    absent=("sidebar-peek-panel",),
    size="1560x900",
)
assert next(node["rect"][2] for node in left_tree["elements"] if node.get("key") == "sidebar") < 2
check(
    "home-sidebar-hover-navigation",
    sign_in + [("move", "watch-sidebar-hover-edge"), ("tap", "episodes"), ("wait", "episodes-page")],
    "الحلقات",
    required=("episodes-page",),
    absent=("sidebar-peek-panel",),
)
compact_home = check(
    "compact-home-cards",
    sign_in + [("wait", "filmstrip-latest-releases")],
    "أفلام صدرت حديثًا",
    required=("home-page", "latest-releases", "family-activity", "upcoming"),
    absent=("home-hero", "home-calendar", "home-card-display"),
    size="360x800",
    scene="arabic-light",
)
compact_boxes = {node["key"]: node["rect"] for node in compact_home["elements"] if "key" in node}
assert compact_boxes["family-activity"][1] < compact_boxes["upcoming"][1]
home_resume = check(
    "wide-home-continue-movie",
    resume_sign_in + [("wait", "continue-play"), ("wait", "continue-picker-trigger")],
    "استئناف المشاهدة",
    required=("continue-feature", "continue-media", "continue-progress", "continue-next", "continue-started"),
    size="1320x900",
    scene="arabic-dark",
)
assert any(node.get("text") == "10:00 / 1:30:00" for node in home_resume["elements"])
check(
    "compact-home-continue-next-episode",
    resume_sign_in + [("wait", "continue-up-next"), ("tap", "continue-up-next"),
                      ("wait", "continue-feature")],
    "الحلقة التجريبية 2",
    required=("continue-details", "continue-up-next"),
    absent=("continue-picker-trigger",),
    size="360x800",
    scene="arabic-light",
)
check(
    "home-continue-jump-to-movie",
    resume_sign_in + [("wait", "continue-next"), ("tap", "continue-next"),
                      ("tap", "continue-picker-trigger"),
                      ("wait", "continue-picker-option-97100000-0000-4000-8000-000000000002"),
                      ("tap", "continue-picker-option-97100000-0000-4000-8000-000000000002")],
    "استئناف المشاهدة",
    required=("continue-feature", "continue-progress"),
    size="1320x900",
    scene="arabic-light",
)
home_episode = next(
    node["key"] for node in home_tree["elements"]
    if "/filmstrip-recent/" in node["path"] and (node.get("key") or "").startswith("recent-")
)
assert any(node.get("key") == f"actions-{home_episode}" for node in home_tree["elements"])
check(
    "home-movies-open-movie-directory",
    sign_in + [("wait", "open-latest-releases"), ("tap", "open-latest-releases"),
               ("wait", "episodes-results-movies-all-public-1")],
    "فيلم المدينة",
    required=("episodes-page", "episodes-results-movies-all-public-1"),
    size="1560x900",
)
check(
    "home-episode-actions",
    sign_in + [("wait", f"actions-{home_episode}"), ("tap", f"actions-{home_episode}"),
               ("wait", "preview-open")],
    "اعرض تفاصيل المشاهدة",
    required=("preview-art", "preview-open"),
    size="900x880",
)
preview_tree = check(
    "home-episode-preview",
    sign_in + [("wait", "filmstrip-latest-releases"), ("focus", home_episode),
               ("key", "ContextMenu"), ("wait", "preview-play"),
               ("key", "Down"), ("key", "Up"), ("key", "Down")],
    "اعرض تفاصيل المشاهدة",
    required=("preview-actions", "preview-play", "preview-open", "preview-work", "preview-watched"),
    absent=("preview-close",),
    size="1560x900",
    scene="arabic-dark",
)
assert any(node.get("key") == "preview-open" and node.get("focused")
           for node in preview_tree["elements"]), "Down must focus the next preview action"
return_to_episode = [
    ("wait", "filmstrip-latest-releases"),
    ("scroll", ("page-viewport-home", -32)),
    ("focus", home_episode),
    ("key", "ContextMenu"), ("wait", "preview-play"), ("key", "Escape"),
]
returned_tree = check(
    "home-episode-preview-dismissed",
    sign_in + return_to_episode,
    "أحدث الحلقات",
    absent=("preview-actions",),
    size="1560x900",
)
returned_episode = next(node for node in returned_tree["elements"] if node.get("key") == home_episode)
assert returned_episode["focused"], "Escape must return focus to the episode card"
glided_tree = check(
    "home-rtl-shelf-glide",
    sign_in + return_to_episode + [("tap", "recent-next")],
    "أحدث الحلقات",
    size="1560x900",
)
glided_episode = next(node for node in glided_tree["elements"] if node.get("key") == home_episode)
assert glided_episode["rect"][0] > returned_episode["rect"][0] + 100, glided_episode
restored_tree = check(
    "home-back-restores-scroll",
    sign_in + return_to_episode + [
        ("tap", home_movie), ("wait", "work-page"),
        ("tap", "page-back"), ("wait", "home-page"),
    ],
    "أحدث الحلقات",
    size="1560x900",
)
restored_episode = next(node for node in restored_tree["elements"] if node.get("key") == home_episode)
assert 0 < restored_episode["rect"][1] < 660, restored_episode
assert abs(restored_episode["rect"][1] - returned_episode["rect"][1]) < 2, restored_episode
planet = "planet-fixture-orbit"
check(
    "browse-planet-preview",
    desktop_sign_in + [
        ("tap", "browse"), ("wait", "planets"), ("focus", "planets"), ("key", "Enter"),
        ("wait", planet), ("focus", planet), ("key", "ContextMenu"), ("wait", "preview-open"),
    ],
    "عالم المدار",
    required=("card-preview-details", "art-space", "preview-open", "preview-art"),
    absent=("browse-page", "preview-close"),
    scene="arabic-light",
)
check(
    "wide-work-card-preview",
    desktop_sign_in + [
        *open_catalog, ("wait", work), ("secondary-click", work),
        ("wait", "preview-open"),
    ],
    "افتح العمل",
    required=("card-preview-details", "art-space", "preview-art"),
    absent=("work-page", "work-release-edge"),
    scene="arabic-dark",
)
check(
    "episode-hold-opens-preview-only",
    desktop_sign_in + catalog + [
        ("scroll", (work_viewport, -510.0)), ("hold", episode), ("wait", "preview-open"),
    ],
    "اعرض تفاصيل المشاهدة",
    required=("work-page", "card-preview-details", "art-space", "preview-watched", f"actions-{episode}"),
    absent=("episode-details", f"work-logo-{episode}"),
    scene="arabic-light",
)
entity = "entity-97600000-0000-4000-8000-000000000002"
check(
    "compact-person-preview",
    sign_in + [
        ("tap", "navigation-toggle"), ("wait", "viewer-nav"),
        ("tap", "browse"), ("wait", "people"), ("focus", "people"), ("key", "Enter"), ("wait", entity), ("focus", entity),
        ("key", "ContextMenu"), ("wait", "preview-open"),
    ],
    "ريم سليم",
    required=("people-page", "card-preview-details", "art-space"),
    size="360x800",
    scene="arabic-light",
)
studio = "entity-97600000-0000-4000-8000-000000000001"
release = f"catalog-{episode}"
release_logo = f"work-logo-{release}"
release_actions = f"actions-{release}"
open_episodes = [("tap", "episodes"), ("wait", "episodes-results-episodes-all-public-1")]
find_episode = [
    ("tap", "episodes-search"), ("type", "رحلة القمر"), ("key", "Enter"),
    ("wait", release_logo),
]
check(
    "episodes-default-feed",
    desktop_sign_in + open_episodes,
    "episodes-page",
    absent=("episode-kind", f"catalog-episode-{live_movie.removeprefix('release-')}"),
    size="1320x900",
    scene="arabic-dark",
)
episode_card = check(
    "episode-card-hover",
    desktop_sign_in + open_episodes + find_episode + [("move", release)],
    release_actions,
    required=(release_logo, release_actions),
    size="1320x900",
    scene="arabic-dark",
)
release_nodes = {node["key"]: node for node in episode_card["elements"] if node.get("key")}
assert release_nodes[release_logo]["rect"][0] > release_nodes[release_actions]["rect"][0]
assert release_nodes[release_logo]["rect"][2:4] == [44, 44]
assert "منذ" in release_nodes[release]["description"] and "2024-" not in release_nodes[release]["description"]
check(
    "episode-card-preview-and-open",
    desktop_sign_in + open_episodes + find_episode + [
        ("tap", release_actions), ("wait", "preview-open"), ("key", "Escape"),
        ("tap", release), ("wait", "episode-details"),
    ],
    "episode-details",
    absent=("card-preview-details",),
    size="1320x900",
)
check(
    "compact-episode-logo-opens-work",
    sign_in + open_drawer + [("tap", "episodes"), ("wait", "episodes-page")] + find_episode
    + [("focus", release_logo), ("key", "Enter"), ("wait", "work-page")],
    "رحلة القمر",
    absent=("episode-details",),
    size="360x800",
    scene="arabic-light",
)
check(
    "movies-navigation-and-search",
    desktop_sign_in + open_episodes + [
        ("tap", "movies"), ("wait", "episodes-results-movies-all-public-1"),
        ("tap", "episodes-search"), ("type", "رسائل الغابة"), ("key", "Enter"),
    ],
    "فيلم رسائل الغابة",
    required=("episodes-page", "episodes-calendar", "catalog-episode-97200000-0000-4000-8000-000000000004"),
    absent=("episode-kind", "catalog-episode-97200000-0000-4000-8000-000000000005"),
    size="1320x900",
)
check(
    "episode-live-search",
    desktop_sign_in + [
        ("tap", "episodes"), ("wait", "episodes-loaded-1"),
        ("tap", "episodes-search"), ("type", "لا يوجد"),
        ("advance", 0.4), ("wait", "episodes-empty"),
    ],
    "لا توجد إصدارات مطابقة.",
)
check(
    "people-name-and-role-filter",
    desktop_sign_in + [
        ("tap", "browse"), ("wait", "people"), ("focus", "people"), ("key", "Enter"), ("wait", entity),
        ("tap", "directory-search"), ("type", "Reem Salim"),
        ("tap", "person-role-trigger"), ("wait", "person-role-option-director"),
        ("tap", "person-role-option-director"),
    ],
    "مخرج",
    required=("people-page", entity, "directory-clear"),
    absent=("entity-97600000-0000-4000-8000-000000000003",),
)
check(
    "studios-hidden-and-shape",
    desktop_sign_in + [
        ("tap", "browse"), ("wait", "studios"), ("focus", "studios"), ("key", "Enter"), ("wait", studio),
        ("tap", "studio-shape-trigger"), ("wait", "studio-shape-option-wide"),
        ("tap", "studio-shape-option-wide"),
        ("tap", "directory-visibility-trigger"),
        ("wait", "directory-visibility-option-all"),
        ("tap", "directory-visibility-option-all"),
        ("wait", "entity-97600000-0000-4000-8000-000000000004"),
    ],
    "استوديو الظل التجريبي",
    required=("studios-page", studio),
    size="1320x900",
    scene="arabic-light",
)
check(
    "episodes-append-on-scroll",
    desktop_sign_in + [
        ("tap", "episodes"), ("wait", "episodes-loaded-1"),
        ("scroll", ("page-viewport-episodes", -5000)), ("wait", "episodes-loaded-2"),
    ],
    "episodes-loaded-2",
    absent=("episodes-next", "episodes-previous"),
    size="1320x900",
)
check(
    "home-recent-opens-episodes",
    sign_in + [
        ("wait", "filmstrip-latest-releases"),
        ("scroll", ("page-viewport-home", -32)),
        ("tap", "open-recent"), ("wait", "episodes-loaded-1"),
    ],
    "episodes-page",
    required=("page-back",),
    size="1560x900",
)
check(
    "planets-search",
    desktop_sign_in + [
        ("tap", "browse"), ("wait", "planets"), ("focus", "planets"), ("key", "Enter"), ("wait", "planet-fixture-orbit"),
        ("tap", "planet-search"), ("type", "لا يوجد"),
    ],
    "لا توجد كواكب مطابقة.",
    required=("planets-page", "planet-search"),
    absent=("planet-fixture-orbit",),
    size="1320x900",
)
planet_detail = desktop_sign_in + [
    ("tap", "browse"), ("wait", "planets"), ("focus", "planets"), ("key", "Enter"), ("wait", "planet-fixture-orbit"),
    ("tap", "planet-fixture-orbit"), ("wait", "planet-page"),
]
check(
    "planet-works-visibility",
    planet_detail + [
        ("tap", "planet-visibility-trigger"), ("wait", "planet-visibility-option-all"),
        ("tap", "planet-visibility-option-all"),
        ("wait", "work-97100000-0000-4000-8000-000000000004"),
    ],
    "عالم المدار",
    required=(work, "planet-back", "planet-sort-trigger"),
    size="1320x900",
)
check(
    "planet-back",
    planet_detail + [("tap", "planet-back"), ("wait", "planets-page")],
    "planet-fixture-orbit",
)
calendar = desktop_sign_in + [("tap", "calendar"), ("wait", "calendar-page")]
check(
    "calendar-month-and-agenda",
    calendar + [
        ("tap", "calendar-month"), ("wait", "calendar-month-grid"),
        ("tap", "calendar-day-2"), ("advance", 0.4),
        ("wait", "calendar-day-detail"), ("tap", "calendar-agenda"),
        ("wait", "calendar-agenda-body"), ("tap", "calendar-year-trigger"),
        ("wait", "calendar-year-option-2023"), ("tap", "calendar-year-option-2023"),
        ("advance", 0.4), ("tap", "calendar-kind-trigger"),
        ("wait", "calendar-kind-option-installments"), ("tap", "calendar-kind-option-installments"),
        ("wait", "calendar-event-97200000-0000-4000-8000-000000000004"),
        ("tap", "calendar-event-97200000-0000-4000-8000-000000000004"),
        ("wait", "work-page"),
    ],
    "فيلم رسائل الغابة",
    required=("work-hero", "work-play", "linked-files"),
    size="1320x900",
    scene="arabic-light",
)
check(
    "compact-calendar-upcoming",
    sign_in + [
        ("tap", "navigation-toggle"), ("wait", "viewer-nav"),
        ("tap", "calendar"), ("wait", "calendar-season-filter"),
        ("tap", "calendar-upcoming"),
        ("wait", "calendar-release-97200000-0000-4000-8000-000000000006"),
        ("tap", "calendar-release-97200000-0000-4000-8000-000000000006"),
        ("wait", "work-hero"),
        ("tap", "work-guide"), ("wait", "work-guide-content"),
    ],
    "دليل الوالدين",
    required=("installment-97200000-0000-4000-8000-000000000006",),
    size="360x800",
    scene="arabic-dark",
)
check(
    "studio-card-opens-filtered-works",
    desktop_sign_in + [
        ("tap", "browse"), ("wait", "studios"), ("focus", "studios"), ("key", "Enter"), ("wait", studio), ("tap", studio),
        ("wait", "browse-page"), ("wait", work),
    ],
    "استوديو مدار",
    required=(work, "page-back"),
    absent=("work-97100000-0000-4000-8000-000000000002",),
)
display_tree = check(
    "browse-display-dialog-width",
    desktop_sign_in + [*open_catalog, ("wait", work), ("tap", "browse-display"), ("wait", "browse-table")],
    "معلومات البطاقة",
    size="1320x900",
    scene="arabic-dark",
)
assert next(node["rect"][2] for node in display_tree["elements"] if node.get("key") == "browse-layout") < 460
check(
    "browse-facet-search-and-review",
    desktop_sign_in + [
        *open_catalog, ("wait", work), ("tap", "browse-filters"),
        ("wait", "browse-facet-search"), ("tap", "browse-facet-search"), ("type", "عالم المدار"),
        ("wait", "browse-option-planets-fixture-orbit"), ("tap", "browse-option-planets-fixture-orbit"),
        ("tap", "browse-filter-selected"), ("wait", "browse-option-planets-fixture-orbit"),
    ],
    "اضغط على خيار لإزالته.",
    required=("browse-filter-count",),
    size="1320x900",
    scene="arabic-light",
)
check(
    "browse-display-and-advanced-filter",
    desktop_sign_in + [
        *open_catalog, ("wait", work),
        ("tap", "browse-display"), ("wait", "browse-table"), ("tap", "browse-table"), ("key", "Escape"),
        ("tap", "browse-filters"), ("wait", "browse-privacy-trigger"),
        ("tap", "browse-privacy-trigger"), ("wait", "browse-privacy-option-private"),
        ("tap", "browse-privacy-option-private"), ("tap", "browse-apply"),
        ("wait", "work-97100000-0000-4000-8000-000000000004"),
    ],
    "الفيلم المخفي",
    absent=(work, "browse-filter-sheet"),
    size="1320x900",
    scene="arabic-light",
)
work_hero = check(
    "work-masthead-wide",
    desktop_sign_in + catalog + [
        ("wait", "work-hero-banner"), ("wait", "work-logo"), ("wait", "work-picture-ready"),
    ],
    "رحلة القمر",
    size="1560x1000",
    scene="arabic-dark",
    required=("work-hero", "work-viewing-card", "work-guide-card", "work-release-poster", "page-back"),
    absent=("work-title",),
)
work_boxes = {node["key"]: node["rect"] for node in work_hero["elements"] if "key" in node}
hero_x, hero_y, hero_width, hero_height = work_boxes["work-hero"]
assert hero_y < 20 and hero_height > 700, work_boxes["work-hero"]
assert hero_x < work_boxes["work-viewing-card"][0] < work_boxes["work-logo"][0] < hero_x + hero_width
assert work_boxes["page-back"][1] < hero_y + 55, work_boxes["page-back"]
check(
    "work-details-and-parental-guide",
    desktop_sign_in + catalog + [
        ("tap", "work-details"), ("wait", "work-info-content"), ("key", "Escape"),
        ("tap", "work-rating"), ("wait", "work-rating-radar"), ("key", "Escape"),
        ("scroll", (work_viewport, -420.0)),
        ("tap", "work-guide"), ("wait", "work-guide-content"),
    ],
    "دليل الوالدين",
    size="1320x900",
    scene="arabic-dark",
)
check(
    "work-discussion-inline",
    desktop_sign_in + catalog + [
        ("tap", "work-discussion"), ("wait", "work-comment"), ("wait", "work-discussion-content"),
    ],
    "نقاش العائلة",
    size="1320x900",
    scene="arabic-dark",
    required=("work-page", "work-discussion-section", "work-comment-send"),
    absent=("work-panel",),
)
check(
    "work-episode-neighbors",
    desktop_sign_in + catalog + [
        ("scroll", (work_viewport, -620.0)), ("tap", episode), ("wait", "episode-next"),
        ("tap", "episode-next"), ("wait", "episode-previous"),
        ("tap", "episode-back"), ("wait", "work-hero"),
    ],
    "الحلقات",
    size="900x880",
    scene="arabic-light",
    absent=("episode-details",),
)
check(
    "reopen-and-view-episode",
    desktop_sign_in + catalog + [
        ("scroll", (work_viewport, -620.0)), ("tap", episode), ("wait", "episode-details"),
        ("tap", "mark-watched"), ("wait", "unwatch"),
        ("tap", "unwatch"), ("wait", "mark-watched"),
        ("tap", "episode-back"), ("wait", "work-page"),
        ("focus", "favorite"), ("key", "Enter"), ("wait", "unfavorite"),
        *open_catalog, ("wait", "browse-page"),
        ("tap", "browse-watch-trigger"), ("wait", "browse-watch-option-favorites"),
        ("tap", "browse-watch-option-favorites"), ("wait", "catalog-results-favorites"),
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
        ("tap", "sign-out"), ("tap", "confirm-settings-action"), ("wait", "account-chooser"),
    ],
    "من يشاهد؟",
)
tree_sidebar = check(
    "rtl-sidebar-and-child-route",
    desktop_sign_in + [
        ("tap", "account"), ("wait", "account-page"),
        ("tap", "profile-collections"), ("wait", "profile-activity"),
        ("tap", "page-back"), ("wait", "account-page"),
        ("tap", "browse"), ("wait", "browse-landing"),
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
    required=("settings-account", "settings-appearance", "settings-connection", "open-torrent-addons",
              "development-tools", "open-card-lab"),
    scene="arabic-dark",
)
assert admin_settings["pointer"]["cursor"] == "pointer", admin_settings["pointer"]
lab = check(
    "card-lab-production-examples",
    desktop_sign_in + [
        ("tap", "settings"), ("wait", "open-card-lab"),
        ("tap", "open-card-lab"), ("wait", "card-lab-episodes"),
    ],
    "الصنّاع والاستوديوهات والكواكب",
    required=("card-lab-page", "card-watched"),
    size="1400x1080",
)
duration_paths = [node["path"] for node in lab["elements"] if node.get("key") == "episode-duration"]
assert any("/movie-lab-" in path for path in duration_paths), duration_paths
assert not any("/movie-no-duration-lab-" in path for path in duration_paths), duration_paths
check(
    "card-lab-in-development-tools",
    desktop_sign_in + [
        ("tap", "settings"), ("wait", "open-card-lab"),
        ("tap", "open-card-lab"), ("wait", "card-lab-page"), ("key", "Escape"),
        ("wait", "settings-page"),
    ],
    "أدوات التطوير",
    size="1400x1080",
    required=("development-tools",),
    absent=("card-lab", "card-lab-page"),
)
member_sign_in = [
    (kind, "friend@demo.local" if value == "admin@demo.local" else value)
    for kind, value in sign_in
]
check(
    "compact-member-navigation",
    resume_sign_in + open_drawer + [
        ("tap", "browse"), ("wait", "library-2"), ("tap", "library-2"),
        ("wait", "library-episodes"), ("tap", "library-episodes"), ("wait", "clear-library-scope"),
        ("key", "Escape"), ("wait", "library-episodes"),
    ] + open_drawer + [
        ("tap", "episodes"), ("wait", "episodes-page"),
    ],
    "الحلقات",
    size="360x800",
    scene="arabic-dark",
    required=("navigation-toggle", "episodes-page"),
    absent=("primary-tabs", "toolbar", "sidebar", "admin"),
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
        ("wait", "connection-card"), ("tap", "cancel-server-change"), ("wait", "account-chooser"),
    ],
    "من يشاهد؟",
    scene="arabic-light",
)

light_settings = check(
    "settings-set-light-appearance",
    member_sign_in + show_sidebar + [("tap", "settings"), ("wait", "settings-page"), ("tap", "light")],
    "مظهر التطبيق",
    scene="arabic-dark",
)
light_reopened = check("appearance-restored-on-restart", [("wait", "account-chooser")], "المظهر الداكن")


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
saved.write_text(json.dumps({**enrollment, "origin": "https://127.0.0.1:1/"}))
for scene, size in [("arabic-dark", "1200x800"), ("arabic-light", "360x640")]:
    check(
        f"entry-recovery-{scene}",
        [("wait", "watch-error"), ("tap", "recheck"), ("wait", "watch-error")],
        "تعذّر الاتصال بالخادم",
        size=size,
        scene=scene,
        required=("saved-server", "change-server", "recheck"),
        absent=("account-chooser", "sign-in"),
    )
enrollment["server_id"] = "97900000-0000-4000-8000-000000000099"
saved.write_text(json.dumps(enrollment))
check("reject-changed-identity", [("wait", "watch-error")], "تغيّرت هوية الخادم")
print("Rune: enrollment and trust checks, keyboard sign-in, catalog and watched/favorite state, RTL and compact navigation, profile, sign-out, and Settings passed.")
