"""Offline checks for project Markdown paths, headings, and skill names."""

import re
import subprocess
from functools import cache
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[2]
LINK = re.compile(r"(?<!\\)\[[^\]\n]*\]\(\s*(?:<([^>\n]+)>|([^\s)]+))")
FENCE = re.compile(r"^ {0,3}(`{3,}|~{3,})(.*)$")
INLINE_CODE = re.compile(r"(`+)(?!`)(.+?)(?<!`)\1(?!`)")
SKILL_NAME = re.compile(r"[a-z0-9]+(?:-[a-z0-9]+)*")
HEADING = re.compile(r"^ {0,3}#{1,6}\s+(.+?)\s*#*\s*$")


def prose(text: str):
    fence = ""
    for line_number, line in enumerate(text.splitlines(), 1):
        marker = FENCE.match(line)
        if marker:
            ticks, rest = marker.groups()
            if not fence:
                fence = ticks
            elif ticks[0] == fence[0] and len(ticks) >= len(fence) and not rest.strip():
                fence = ""
            continue
        if not fence:
            yield line_number, line


@cache
def anchors(path: Path) -> set[str]:
    result: set[str] = set()
    for _, line in prose(path.read_text(encoding="utf-8")):
        heading = HEADING.match(line)
        if heading:
            title = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", heading[1]).lower()
            base = re.sub(r"[^\w -]", "", title).replace(" ", "-")
            anchor = base
            suffix = 0
            while anchor in result:
                suffix += 1
                anchor = f"{base}-{suffix}"
            result.add(anchor)
        result.update(re.findall(r'<(?:a|span)\s+(?:name|id)="([^"]+)"', line))
    return result


def website_anchor(path: Path, fragment: str) -> bool:
    content = ROOT / "apps/website/content"
    if not path.is_relative_to(content) or not fragment.startswith("docs/"):
        return False
    _, article, *heading = fragment.split("/")
    target = content / "guides" / f"{article}.md"
    return target.is_file() and (not heading or len(heading) == 1 and heading[0] in anchors(target))


def check_links(path: Path, text: str) -> list[str]:
    errors = []
    for line_number, line in prose(text):
        for match in LINK.finditer(INLINE_CODE.sub("", line)):
            destination = match[1] or match[2]
            url = urlsplit(destination)
            if url.scheme or url.netloc:
                continue
            local_path = unquote(url.path)
            base = ROOT if local_path.startswith("/") else path.parent
            target = (base / local_path.lstrip("/")).resolve() if local_path else path
            location = f"{path.relative_to(ROOT)}:{line_number}"
            if not target.is_relative_to(ROOT) or not target.exists():
                errors.append(f"{location}: broken local link: {destination}")
            elif url.fragment and target.is_file() and target.suffix.lower() == ".md":
                fragment = unquote(url.fragment)
                if fragment not in anchors(target) and not website_anchor(path, fragment):
                    errors.append(f"{location}: unknown heading: {destination}")
    return errors


def main() -> int:
    paths = subprocess.check_output(
        ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", "*.md"],
        cwd=ROOT, text=True,
    )
    docs = {ROOT / path for path in paths.split("\0") if path and (ROOT / path).is_file()}
    skills = docs.intersection((ROOT / ".agents/skills").glob("*/SKILL.md"))
    errors = []
    for path in sorted(docs):
        text = path.read_text(encoding="utf-8")
        errors.extend(check_links(path, text))
        if path in skills:
            parts = text.split("---\n", 2)
            metadata = parts[1] if len(parts) == 3 and not parts[0] else ""
            name = re.search(r"^name:\s*(\S+)\s*$", metadata, re.MULTILINE)
            if (
                not name
                or not SKILL_NAME.fullmatch(name[1])
                or name[1] != path.parent.name
                or len(name[1]) > 64
            ):
                errors.append(
                    f"{path.relative_to(ROOT)}: skill name must match its directory"
                )
    if errors:
        print("\n".join(errors))
        return 1
    print(f"Checked local links and headings in {len(docs)} Markdown files ({len(skills)} skills).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
