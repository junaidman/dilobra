"""Regression checks for the Android source configuration shipped by Dilobra."""

import json
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path
from urllib.parse import urlsplit


ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "app/src"
FILTERS = ROOT / "ad-blocking/ad-blocking-impl"
ANDROID = "{http://schemas.android.com/apk/res/android}"


class AndroidPolicyTest(unittest.TestCase):
    def test_release_trust_anchors(self):
        app = ET.parse(APP / "main/AndroidManifest.xml").find("application")
        self.assertEqual(app.get(ANDROID + "networkSecurityConfig"), "@xml/network_security_config")
        for flavor in ("play", "fdroid"):
            with self.subTest(flavor=flavor):
                config = ET.parse(APP / flavor / "res/xml/network_security_config.xml")
                # A debugging proxy may use user certificates in debug builds only.
                anchors = config.findall("./base-config//certificates") + config.findall("./domain-config//certificates")
                self.assertTrue(anchors)
                for anchor in anchors:
                    self.assertIn(anchor.get("src"), {"system", "@raw/isrg_root_x1", "@raw/isrg_root_x2"})

    def test_cloud_backup_exclusions(self):
        app = ET.parse(APP / "main/AndroidManifest.xml").find("application")
        xml = APP / "main/res/xml"
        old = "backup_rules_android_11_and_older"
        new = "backup_rules_android_12_upwards"
        self.assertEqual(app.get(ANDROID + "fullBackupContent"), "@xml/" + old)
        self.assertEqual(app.get(ANDROID + "dataExtractionRules"), "@xml/" + new)
        includes = ET.parse(xml / f"{old}.xml").findall("include")
        self.assertTrue(includes)
        for entry in includes:
            self.assertEqual(entry.get("requireFlags"), "deviceToDeviceTransfer", entry.attrib)
        cloud = ET.parse(xml / f"{new}.xml").find("cloud-backup")
        self.assertIsNotNone(cloud)
        excluded = {e.get("domain") for e in cloud.findall("exclude") if e.get("path") == "."}
        self.assertLessEqual({"file", "database", "sharedpref", "external", "root"}, excluded)

    def test_filter_sources_match_bundled_files(self):
        manifest = FILTERS / "src/main/assets/dilobra-lists.json"
        sources = json.loads(manifest.read_text(encoding="utf-8"))
        self.assertTrue(sources)
        for source in sources:
            with self.subTest(source=source["file"]):
                url = urlsplit(source["url"])
                self.assertEqual(url.scheme, "https")
                self.assertIn(url.netloc, {"raw.githubusercontent.com", "easylist-downloads.adblockplus.org"})
                data = (FILTERS / "native" / source["file"]).read_bytes()
                self.assertEqual(len(data), source["bytes"])
                self.assertNotIn(b"\0", data)
                headers = data.decode("utf-8").splitlines()[:16]
                self.assertIn(source["header"], [line.strip() for line in headers])


if __name__ == "__main__":
    unittest.main()
