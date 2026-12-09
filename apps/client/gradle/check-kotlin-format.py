"""Enforce the repository Kotlin whitespace conventions without formatting generated sources."""

import re
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[1]
files = [
    *root.glob("*.kts"),
    *(root / "androidApp").glob("*.kts"),
    *(root / "src").rglob("*.kt"),
    *(root / "androidApp/src").rglob("*.kt"),
]
issues = []
for path in sorted(files):
    source = path.read_bytes()
    if not source.endswith(b"\n") or b"\r" in source:
        issues.append(f"{path.relative_to(root)}: expected LF and a final newline")
    shared_ui = path.is_relative_to(root / "src/commonMain")
    for number, line in enumerate(source.splitlines(), start=1):
        if shared_ui and path.name != "ViewerControls.kt" and re.match(rb"\s*DropdownMenu\s*\(", line):
            issues.append(f"{path.relative_to(root)}:{number}: use the shared ViewerMenu")
        if line != line.rstrip() or b"\t" in line[:len(line) - len(line.lstrip())]:
            issues.append(f"{path.relative_to(root)}:{number}: invalid indentation or trailing whitespace")
if issues:
    print("\n".join(issues), file=sys.stderr)
    sys.exit(1)
print(f"Checked Kotlin whitespace in {len(files)} source and build files")
