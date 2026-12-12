"""Check that every preset has a correctly wired launcher entry and adaptive icon."""
import re
import unittest
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ANDROID = "{http://schemas.android.com/apk/res/android}"


class LauncherIconsTest(unittest.TestCase):
    def test_every_preset_has_one_alias_and_an_icon(self):
        source = ROOT / "src/com/evan/batterydirect"
        palette = (source / "LauncherPalette.java").read_text()
        variants = re.findall(r'^    ([A-Z]+)\("([A-Za-z]+)",0x[0-9a-f]+\)', palette, re.M)
        self.assertGreater(len(variants), 8)
        aliases = ET.parse(ROOT / "AndroidManifest.xml").findall("./application/activity-alias")
        by_name = {node.get(ANDROID + "name"): node for node in aliases}
        self.assertEqual(set(by_name), {".Launcher" + label for _, label in variants})
        self.assertEqual(len(by_name), len(aliases))
        runtime_icons = (source / "LauncherIcons.java").read_text()
        battery_colors = set()
        for name, label in variants:
            with self.subTest(preset=label):
                alias = by_name[".Launcher" + label]
                self.assertEqual(alias.get(ANDROID + "targetActivity"), ".Main")
                self.assertEqual(alias.get(ANDROID + "enabled"), str(name == "TEAL").lower())
                self.assertEqual(alias.get(ANDROID + "exported"), "true")
                self.assertEqual(alias.find("intent-filter/action").get(ANDROID + "name"),
                                 "android.intent.action.MAIN")
                self.assertEqual(alias.find("intent-filter/category").get(ANDROID + "name"),
                                 "android.intent.category.LAUNCHER")
                suffix = "" if name == "TEAL" else "_" + name.lower()
                self.assertEqual(alias.get(ANDROID + "icon"), "@mipmap/ic_launcher" + suffix)
                case = "default" if name == "TEAL" else "case " + name
                self.assertIn(f"{case}:return R.mipmap.ic_launcher{suffix};", runtime_icons)
                icon = ET.parse(ROOT / f"res/mipmap-anydpi-v26/ic_launcher{suffix}.xml")
                self.assertEqual(icon.find("background").get(ANDROID + "drawable"), "@color/launcher_background")
                self.assertEqual(icon.find("foreground").get(ANDROID + "drawable"),
                                 "@drawable/ic_launcher_mark" + suffix)
                glyph = ET.parse(ROOT / f"res/drawable/ic_launcher_mark{suffix}.xml").findall("path")
                self.assertEqual(glyph[0].get(ANDROID + "fillColor"), "#ECEEF0")
                battery_colors.add(glyph[1].get(ANDROID + "fillColor"))
        self.assertEqual(len(battery_colors), len(variants))
