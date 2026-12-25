"""Check the exact scripts and styles allowed in the bundled offline game."""

import argparse
import base64
import hashlib
import re
from pathlib import Path


GAME = Path(__file__).resolve().parents[1] / "app/src/main/assets/dilobra_roll.html"


def hashes(html, tag):
    # WebView hashes the contents of each inline element, including whitespace.
    blocks = re.findall(f"<{tag}>(.*?)</{tag}>", html, flags=re.DOTALL)
    if not blocks or len(blocks) != html.count(f"<{tag}"):
        raise ValueError(f"Expected self-contained <{tag}> elements without attributes")
    digests = (hashlib.sha256(block.encode()).digest() for block in blocks)
    return " ".join(f"'sha256-{base64.b64encode(digest).decode()}'" for digest in digests)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true", help="Update hashes after reviewing the game changes")
    args = parser.parse_args()
    html = GAME.read_text(encoding="utf-8")
    policy = (
        "default-src 'none'; base-uri 'none'; form-action 'none'; img-src data:; "
        f"script-src {hashes(html, 'script')}; style-src {hashes(html, 'style')}"
    )
    meta = f'<meta http-equiv="Content-Security-Policy" content="{policy}">'
    marker = '<meta charset="utf-8">\n'
    if html.count(marker) != 1:
        raise ValueError("Expected one UTF-8 declaration at the start of the game")
    cleaned = re.sub(r'^<meta http-equiv="Content-Security-Policy".*?>\n', "", html, flags=re.MULTILINE)
    updated = cleaned.replace(marker, marker + meta + "\n")
    if html != updated:
        if not args.write:
            raise SystemExit("Review game changes, then run python3 scripts/offline_game_policy.py --write")
        GAME.write_text(updated, encoding="utf-8")


if __name__ == "__main__":
    main()
