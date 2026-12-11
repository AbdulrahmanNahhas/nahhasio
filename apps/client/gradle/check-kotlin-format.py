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
owned_controls = {
    b"Button": "DesignAction or ViewerAction",
    b"TextButton": "ViewerAction",
    b"OutlinedButton": "ViewerAction",
    b"FilledTonalButton": "ViewerAction",
    b"FilterChip": "ViewerChip",
    b"OutlinedTextField": "ViewerField",
    b"HorizontalDivider": "ViewerDivider",
    b"DropdownMenu": "DesignDropdown or DesignAnchored",
}
control_call = re.compile(rb"\b(" + b"|".join(owned_controls) + rb")\s*\(")
for path in sorted(files):
    source = path.read_bytes()
    if not source.endswith(b"\n") or b"\r" in source:
        issues.append(f"{path.relative_to(root)}: expected LF and a final newline")
    feature_ui = path.is_relative_to(root / "src/commonMain") and path.parent.name != "ui"
    for number, line in enumerate(source.splitlines(), start=1):
        control = control_call.search(line) if feature_ui else None
        if control:
            issues.append(f"{path.relative_to(root)}:{number}: use {owned_controls[control[1]]} from the shared UI package")
        if line != line.rstrip() or b"\t" in line[:len(line) - len(line.lstrip())]:
            issues.append(f"{path.relative_to(root)}:{number}: invalid indentation or trailing whitespace")
if issues:
    print("\n".join(issues), file=sys.stderr)
    sys.exit(1)
print(f"Checked Kotlin whitespace in {len(files)} source and build files")
