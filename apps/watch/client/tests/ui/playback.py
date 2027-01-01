"""Live Rune window, disposable HTTPS viewer and loopback seeder only."""

import hashlib
import json
import os
from pathlib import Path
import subprocess
import time
import tomllib


def exercise(binary, root, env, sign_in, catalog, tree, *, torrent_only):
    socket = root / "watch.sock"
    cli = Path("target/nahhas-rune/bin/rune")
    episodes = list(dict.fromkeys(
        e["key"] for e in tree["elements"] if (e.get("key") or "").startswith("episode-")
    ))
    options = dict(env, NAHHAS_PLAYER_MUTE="1", NAHHAS_PLAYER_METRICS="1")
    if torrent_only:
        options.pop("NAHHAS_WATCH_FILE", None)
    else:
        options["NAHHAS_WATCH_FILE"] = str(root / "library/motion.mp4")
    results = Path("target/nahhas-rune/benchmarks")
    results.mkdir(parents=True, exist_ok=True)
    report = results / f"playback-{time.time_ns()}.json"
    with Path(binary).open("rb") as executable:
        digest = hashlib.file_digest(executable, "sha256").hexdigest()
    measurements = {
        "rune": tomllib.loads(Path("Cargo.toml").read_text())["workspace"]["dependencies"]["rune"]["rev"],
        "binary_sha256": digest,
        "software": "NAHHAS_PLAYER_SOFTWARE" in options,
        "display": options.get("NAHHAS_TEST_DISPLAY", "desktop"),
        "scope": "torrent smoke" if torrent_only else "full playback",
        "fixture": "480x270 h264 30fps, 18s, AAC x2, Arabic mov_text",
        "samples": {},
        "passed": False,
    }

    def sample():
        base = Path(f"/proc/{proc.pid}")
        fields = (base / "stat").read_text().split()
        memory = {k.rstrip(":"): int(v) for k, v, *_ in
                  (line.split() for line in (base / "smaps_rollup").read_text().splitlines())
                  if k in ("Rss:", "Pss:")}
        return dict(rss_kib=memory["Rss"], pss_kib=memory["Pss"],
                    cpu_s=(int(fields[13]) + int(fields[14])) / os.sysconf("SC_CLK_TCK"),
                    elapsed_s=round(time.monotonic() - start, 3))

    def inspect(*args, payload=None):
        result = subprocess.run([cli, "inspect", "--socket", socket, *args], text=True,
                                input=payload, capture_output=True, timeout=25)
        if result.returncode:
            if args[0] == "wait":
                status_keys = {
                    "player-time", "player-error", "resume", "pause", "replay", "preparing",
                    "watch-error", "watch-loading", "play-0", "home-page", "work-page",
                    "episode-details", "torrent-sources",
                }
                print("Watch status:", [
                    (node.get("key"), node.get("text"))
                    for node in inspect("tree")["tree"]["elements"]
                    if node.get("key") in status_keys or (node.get("text") or "").startswith(
                        ("الصوت ·", "الترجمة ·", "لا توجد مصادر")
                    )
                ])
            raise AssertionError(f"{args[0]}: {result.stderr[:300]}")
        return json.loads(result.stdout)

    def wait(key):
        inspect("wait", "--key", key, "--timeout", "18")

    def click(key):
        wait(key)
        revision = inspect("tree")["revision"]
        inspect("action", "--revision", str(revision), "--key", key, "click")

    def tap(key):
        wait(key)
        try:
            inspect("input", "--stdin", payload=json.dumps([{"type": "tap", "key": key}]))
        except AssertionError as exc:
            if "is not shown" not in str(exc):
                raise
            click(key)

    def run(actions):
        for kind, value in actions:
            if kind == "tap":
                tap(value)
            elif kind == "wait":
                wait(value)
            elif kind == "key":
                inspect("input", "--stdin", payload=json.dumps([{"type": "key", "name": value}]))
            else:
                inspect("input", "--stdin", payload=json.dumps([{"type": "type", "text": value}]))

    def play(name):
        def frame(crop="crop=iw/3:ih/8:iw/3:ih/3"):
            path = root / f"frame-{time.monotonic_ns()}.png"
            inspect("snap",path)
            # Compare the video interior, excluding the controls and elapsed time.
            pixels = subprocess.check_output(["ffmpeg","-v","error","-i",path,
                "-vf",crop,"-f","rawvideo","-pix_fmt","rgb24","-"])
            assert len(set(pixels)) > 32, "blank video frame"
            return hashlib.sha256(pixels).digest()

        wait("pause")
        inspect("wait", "--text", "00:00:01", "--timeout", "10")
        first = frame()
        inspect("wait", "--text", "00:00:03", "--timeout", "12")
        measurements["samples"][name] = sample()
        tap("pause")
        wait("resume")
        assert first != frame(), "static video"
        if torrent_only:
            tap("close-player")
            wait("episode-details")
            print("Watch native torrent: source discovery, lease, moving frames and close passed.")
            return
        subtitle_region = "crop=iw/2:ih/6:iw/4:ih/2"
        subtitled = frame(subtitle_region)
        tap("subtitles")
        inspect("wait", "--text", "الترجمة · 0", "--timeout", "4")
        assert subtitled != frame(subtitle_region), "subtitle did not change video pixels"
        tap("subtitles")
        audit = inspect("a11y-audit", "--contrast")
        assert audit["count"] == 0, audit
        tap("audio")
        inspect("wait", "--text", "الصوت · 2", "--timeout", "4")
        inspect("wait", "--text", "الترجمة · 1", "--timeout", "4")
        tap("seek-forward")
        inspect("wait", "--text", "00:00:13", "--timeout", "5")
        tap("fullscreen")
        inspect("wait", "--text", "تصغير", "--timeout", "5")
        tap("resume")
        inspect("wait", "--text", "00:00:15", "--timeout", "6")
        tap("fullscreen")
        inspect("wait", "--text", "ملء الشاشة", "--timeout", "5")
        if name == "device":
            tap("close-player")
        else:
            tap("save-progress")
            wait("saved-position")
        print(f"Watch native {name}: clock, pause, audio 2, subtitles, seek, fullscreen, resume and close passed.")

    with (root / "player.log").open("w") as log:
        start = time.monotonic()
        proc = subprocess.Popen([binary, "--inspect-socket", socket], env=options, stderr=log)
        try:
            deadline = time.monotonic() + 8
            while not socket.exists() and time.monotonic() < deadline and proc.poll() is None:
                time.sleep(0.05)
            if not torrent_only:
                play("device")
            run(sign_in + catalog)
            sources = [(episodes[0], "torrent-sources")]
            activate = click if torrent_only else tap
            if not torrent_only:
                sources.insert(0, (episodes[1], "linked-files"))
            for index, (episode, key) in enumerate(sources):
                if index:
                    activate("episode-back")
                activate(episode)
                activate(key)
                activate("play-0")
                play(key)
            measurements["passed"] = True
        finally:
            proc.terminate()
            proc.wait(timeout=5)
            lines = (root / "player.log").read_text().splitlines()
            measurements["metrics"] = [line for line in lines if line.startswith(("watch-frame ", "watch-lease "))]
            report.write_text(json.dumps(measurements, indent=2) + "\n")
            print("Watch metrics:", report)
            for line in lines:
                if line.startswith(("watch-frame ", "rune: GPU", "MESA:", "rune: unkeyed")):
                    print(line)
