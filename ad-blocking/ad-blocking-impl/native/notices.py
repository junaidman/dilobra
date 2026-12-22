"""Collect the notices for the Android Rust dependency tree into an APK asset."""
import json
import os
import subprocess
from pathlib import Path

cmd = [
    "cargo", "metadata", "--locked", "--format-version", "1",
    "--filter-platform", "aarch64-linux-android",
]
if os.environ.get("DILOBRA_CARGO_OFFLINE") == "1":
    cmd.append("--offline")
metadata = subprocess.check_output(cmd)
packages = json.loads(metadata)["packages"]
texts = {}
notices = [
    "Dilobra ad blocking",
    "Brave adblock-rust v0.13.10, Mozilla Public License 2.0",
    "Source https://github.com/brave/adblock-rust/tree/v0.13.10",
    "",
    "EasyList and EasyPrivacy by The EasyList authors (https://easylist.to/).",
    "The compiled EasyList and EasyPrivacy rules are provided under CC BY-SA 3.0.",
    "https://creativecommons.org/licenses/by-sa/3.0/",
    *Path("easylist.txt").read_text().splitlines()[1:6],
    *Path("filters/easyprivacy.txt").read_text().splitlines()[1:6],
    "",
    "uBlock Origin lists, copyright uAssets contributors (GPL v3).",
    "https://github.com/uBlockOrigin/uAssets",
    "Selected scriptlets and helpers extracted from uBlock Origin, Raymond Hill and contributors, GPL v3 or later.",
    "https://github.com/gorhill/uBlock/tree/master/src/js/resources",
    "Brave custom lists, Brave contributors (MPL 2.0).",
    "https://github.com/brave/adblock-lists",
    "Source and regeneration instructions: https://github.com/junaidman/dilobra/tree/main/ad-blocking/ad-blocking-impl/native",
    "",
    "HaGeZi Multi LIGHT, HaGeZi and contributors (GPL v3).",
    "https://github.com/hagezi/dns-blocklists",
    "Dilobra restricts these domain rules to third-party requests in the Brave engine.",
    *Path("filters/hagezi-light.txt").read_text().splitlines()[9:11],
    "",
    "Filter sources",
    *[entry["url"] for entry in json.loads(Path("../src/main/assets/dilobra-lists.json").read_text())],
    "",
    Path("filters/COPYING-uAssets").read_text(),
    Path("filters/LICENSE-Brave").read_text(),
    Path("filters/LICENSE-HaGeZi").read_text(),
    "",
    "Rust dependencies",
]
apache = next(Path(p["manifest_path"]).parent / "LICENSE-APACHE" for p in packages
              if (Path(p["manifest_path"]).parent / "LICENSE-APACHE").is_file())
for package in packages:
    if not package["source"]:
        continue
    name = package["name"]
    location = Path(package["manifest_path"]).parent
    files = sorted(f for f in location.iterdir() if f.is_file() and f.name.lower().startswith(
        ("license", "licence", "copying", "notice")))
    if name in {"cesu8", "flatbuffers", "jni-sys-macros"} and not files:
        files = [apache]
    licenses = [file.read_text().strip() for file in files]
    if name == "seahash" and not licenses:
        mit = next(Path(p["manifest_path"]).parent / "LICENSE" for p in packages if p["name"] == "psl")
        licenses = ["MIT License\n\nSeaHash contributors, ticki and Tom Almeida\n\nPermission is hereby granted" +
                    mit.read_text().split("Permission is hereby granted", 1)[1].strip("\n")]
    if not licenses:
        raise ValueError("Missing license for " + name)
    ids = [str(texts.setdefault(content, len(texts) + 1)) for content in licenses]
    notices.append(f'{name} {package["version"]} ({package["license"]})  [{", ".join(ids)}]')
    notices.append("https://crates.io/crates/" + name + "/" + package["version"])
for content, number in texts.items():
    notices.extend(["", f"[{number}]", content, ""])
notices_out = Path("../src/main/assets/dilobra-adblock-notices.txt")
new_text = "\n".join(notices)
if not notices_out.is_file() or notices_out.read_text() != new_text:
    notices_out.write_text(new_text)
