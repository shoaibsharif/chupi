"""Check local GitHub Markdown links, heading anchors, and shell example syntax."""
from pathlib import Path
import re
import subprocess
from urllib.parse import unquote, urlsplit
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parent.parent
pages = sorted([*ROOT.glob("*.md"), *ROOT.glob("*/README.md"), *(ROOT / "docs").rglob("*.md"),
                *(ROOT / ".github").rglob("*.md")])
anchors = {}
links = []
errors = []
for path in pages:
    text = path.read_text(encoding="utf-8")
    relative = path.relative_to(ROOT)
    anchors[path] = set()
    for block in re.finditer(r"^```sh\n(.*?)^```", text, re.S | re.M):
        if subprocess.run(["bash", "-n"], input=block[1], text=True).returncode:
            errors.append(f"{relative}: invalid shell example")
    for num, line in enumerate(text.splitlines(), 1):
        if heading := re.match(r"^#{1,6} (.*)", line):
            label = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", heading[1])
            slug = re.sub(r"[^\w -]", "", label.lower()).replace(" ", "-")
            if slug in anchors[path]:
                errors.append(f"{relative}:{num}: duplicate heading {slug}")
            anchors[path].add(slug)
        anchors[path].update(re.findall(r'<a (?:id|name)="([^"]+)"', line))
        for dest in re.findall(r"\]\(([^)]+)\)", line):
            url = urlsplit(dest)
            if url.scheme == "https":
                continue
            target = (path.parent / unquote(url.path)).resolve() if url.path else path
            links.append((relative, num, dest, target, unquote(url.fragment)))

for relative, num, dest, target, anchor in links:
    if ROOT not in target.parents or not target.exists():
        errors.append(f"{relative}:{num}: missing destination {dest}")
    elif anchor and anchor not in anchors.get(target, set()):
        errors.append(f"{relative}:{num}: missing heading {dest}")

ElementTree.parse(ROOT / "docs/images/dictation.svg")
if errors:
    raise SystemExit("\n".join(errors))
print(f"Checked {len(pages)} Markdown files and {len(links)} local links.")
