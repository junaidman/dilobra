"""Bundle the default offline model, checking each Mozilla attachment before packaging."""
from hashlib import sha256
import json
from pathlib import Path
import urllib.request

root = Path(__file__).resolve().parents[1] / "app"
catalog = json.loads((root / "src/main/assets/bergamot/packs.json").read_text())
destination = root / "build/generated/dilobra/assets/bergamot"
destination.mkdir(parents=True, exist_ok=True)
for part, (location, size, digest) in catalog["ja_en"].items():
    target = destination / digest
    if target.exists() and sha256(target.read_bytes()).hexdigest() == digest:
        continue
    with urllib.request.urlopen("https://firefox-settings-attachments.cdn.mozilla.net/" + location, timeout=120) as response:
        data = response.read(size + 1)
    if len(data) != size or sha256(data).hexdigest() != digest:
        raise ValueError(f"Invalid Japanese model component {part}")
    target.write_bytes(data)
