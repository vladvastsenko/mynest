from pathlib import Path
import re
import xml.etree.ElementTree as ET

root = Path("app/src/main/res")
# Third-party subscription marks are for developer previews only.
for path in Path("app/src").glob("*/res/**/sub_brand_*"):
    assert path.relative_to("app/src").parts[0] == "debug", path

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
    # Free is feature copy, not a MyNest brand name; localized plans must not expose English copy.
    for key in ("free_plan", "free_mode", "free_needs_internet", "privacy_ads"):
        assert not re.search(r"\\bFree\\b", localized[key].text or ""), (p, key)
    for k,e in localized.items():
        assert sorted(re.findall(r"%\d+\$[sdif]",e.text or "")) == sorted(re.findall(r"%\d+\$[sdif]",base[k].text or "")), (p,k)
assert found == expected, found
assert {e.attrib[ns+"name"] for e in ET.parse(root/"xml/locales_config.xml").getroot()} == expected
code = "\n".join(p.read_text(encoding="utf-8") for p in Path("app/src/main/java").rglob("*.kt"))
assert set(re.findall(r"(?<!android\.)R\.string\.(\w+)",code)) <= set(base)
# A narrow source guard: network SDK imports belong only to the monetization package.
for path in Path("app/src/main/java").rglob("*.kt"):
    if "monetization" in path.parts or path.as_posix().endswith("/core/OcrModelStore.kt"):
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

# Brand assets must be the exact approved originals, including in debug CI.
import hashlib
import struct
branding = {
    "app/src/main/res/drawable-nodpi/mynest_brand_icon.png": ((1254, 1254), "696d0064146bc3db9395de9eae300f9cef40d74052ed03413c589c630966cfb6"),
    "app/src/main/res/drawable-nodpi/mynest_welcome.png": ((941, 1672), "cf141f3e4338aaeb73983e9125d3e9730303253334c7661fd51ab24096afc828"),
    "docs/branding/mynest_promo.png": ((1672, 941), "68574f7f347bc44cdab9c19bd3f5cb7f4b9443ef8787b5078bb440d3ff0edf7b")
}
for path, (dimensions, digest) in branding.items():
    data = Path(path).read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR", path
    assert struct.unpack(">II", data[16:24]) == dimensions, path
    assert hashlib.sha256(data).hexdigest() == digest, path
assert manifest.find("application").attrib[ns+"icon"] == "@drawable/mynest_brand_icon"
assert "R.drawable.mynest_welcome" in code
print("Approved branding: three original PNGs, SHA-256, dimensions and direct resource references verified")

# Verify the original uploaded MyNest module artwork is used without alteration.
module_art = ["assets","transport","medicine","supplies","care","documents","shopping","expenses","income","subscriptions","pets","utilities"]
for module in module_art:
    filename = f"ic_mynest_{module}.png"
    data = (root / "drawable-nodpi" / filename).read_bytes()
    assert data == Path(filename).read_bytes(), filename
    assert data[:8] == b"\x89PNG\r\n\x1a\n" and data[12:16] == b"IHDR", filename
    assert struct.unpack(">II", data[16:24]) == (384, 384), filename
    assert data[25] in (4, 6) or b"tRNS" in data, filename
    assert f"R.drawable.ic_mynest_{module}" in code, filename
print("All 12 original MyNest module icons: PNG dimensions, transparency format and resource references verified")
