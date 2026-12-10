from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path("app/src/main/res")
expected = {"en","fi","ru","et","sv","nb","da","de","fr","es","it","pl","lt","lv","nl","pt","cs","sk","hu","ro","bg","hr","sl","el","uk"}
ns = "{http://schemas.android.com/apk/res/android}"
def strings(p):
    items = [e for f in p.parent.glob("*.xml") for e in ET.parse(f).getroot().findall("string")]
    names = [e.attrib["name"] for e in items]
    assert len(set(names)) == len(names), p
    assert all((e.text or "").strip() for e in items), p
    return {e.attrib["name"]: e for e in items}
base = strings(root / "values/strings.xml")
translatable = {k for k,e in base.items() if e.get("translatable") != "false"}
found = {"en"}
for p in root.glob("values-*/strings.xml"):
    found.add(p.parent.name[7:])
    localized = strings(p)
    assert set(localized) == translatable, (p, translatable - set(localized), set(localized)-translatable)
    for k,e in localized.items():
        assert sorted(re.findall(r"%\d+\$[sdif]",e.text or "")) == sorted(re.findall(r"%\d+\$[sdif]",base[k].text or "")), (p,k)
assert found == expected, found
assert {e.attrib[ns+"name"] for e in ET.parse(root/"xml/locales_config.xml").getroot()} == expected
code = "\n".join(p.read_text(encoding="utf-8") for p in Path("app/src/main/java").rglob("*.kt"))
assert set(re.findall(r"(?<!android\.)R\.string\.(\w+)",code)) <= set(base)
# A narrow source guard: network SDK imports belong only to the monetization package.
for path in Path("app/src/main/java").rglob("*.kt"):
    if "monetization" in path.parts:
        continue
    source = path.read_text(encoding="utf-8")
    assert not re.search(r"^\s*import\s+(?:com\.google\.android\.gms\.ads|com\.google\.android\.ump|com\.android\.billingclient|okhttp3|retrofit2|java\.net\.(?:URL|HttpURLConnection|Socket)|android\.webkit\.WebView)\b", source, re.M), path
manifest = ET.parse("app/src/main/AndroidManifest.xml").getroot()
assert manifest.find("application").attrib[ns+"allowBackup"] == "false"
assert any(e.attrib.get(ns+"name") == "android.permission.INTERNET" for e in manifest.findall("uses-permission"))
assert any(e.attrib.get(ns+"name") == "com.google.android.gms.permission.AD_ID" and e.attrib.get("{http://schemas.android.com/tools}node")=="remove" for e in manifest.findall("uses-permission"))
for name in ("backup_rules.xml", "data_extraction_rules.xml"):
    ET.parse(root/"xml"/name)
print(f"Verified {len(expected)} locales, {len(translatable)} localized strings per locale, {len(base)-len(translatable)} shared strings, backup and network manifest policy")
