from pathlib import Path
import xml.etree.ElementTree as ET
root = Path("app/src/main/res")
expected = {"en","fi","ru","et","sv","nb","da","de","fr","es","it","pl","lt","lv","nl","pt","cs","sk","hu","ro","bg","hr","sl","el","uk"}
ns = "{http://schemas.android.com/apk/res/android}"
def keys(p):
    items = ET.parse(p).getroot().findall("string")
    names = [e.attrib["name"] for e in items]
    assert len(set(names)) == len(names), p
    assert all((e.text or "").strip() for e in items), p
    return set(names)
base = keys(root / "values/strings.xml")
found = {"en"}
for p in root.glob("values-*/strings.xml"):
    found.add(p.parent.name[7:])
    assert keys(p) == base, p
assert found == expected, found
assert {e.attrib[ns+"name"] for e in ET.parse(root/"xml/locales_config.xml").getroot()} == expected
manifest = ET.parse("app/src/main/AndroidManifest.xml").getroot()
assert manifest.find("application").attrib[ns+"allowBackup"] == "false"
assert all(e.attrib.get("{http://schemas.android.com/tools}node") == "remove" for e in manifest.findall("uses-permission") if e.attrib.get(ns+"name") == "android.permission.INTERNET")
print(f"Verified {len(expected)} locales, {len(base)} strings per locale, backup and network manifest policy")
