"""Verify the actual release bundle using bundletool's decoded XML manifest."""

import re
import struct
import sys
import xml.etree.ElementTree as ET
import zipfile

ANDROID = "{http://schemas.android.com/apk/res/android}"
EXPECTED = dict(
    package="fi.vladi.mynest", code="45", version="0.7.14", target="36", minimum="26"
)
ALLOWED_PERMISSIONS = {
    "android.permission.USE_BIOMETRIC", "android.permission.USE_FINGERPRINT",
    "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE",
    "com.android.vending.BILLING", "android.permission.ACCESS_ADSERVICES_ATTRIBUTION",
    "android.permission.ACCESS_ADSERVICES_TOPICS",
    "android.permission.ACCESS_ADSERVICES_CUSTOM_AUDIENCE",
    "android.permission.CAMERA", "android.permission.POST_NOTIFICATIONS",
    "android.permission.RECEIVE_BOOT_COMPLETED", "android.permission.WAKE_LOCK",
    "android.permission.VIBRATE", "fi.vladi.mynest.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
}
ALLOWED_EXPORTED = {
    ("activity", "fi.vladi.mynest.MainActivity", None),
    ("receiver", "androidx.profileinstaller.ProfileInstallReceiver", "android.permission.DUMP"),
    ("service", "androidx.work.impl.background.systemjob.SystemJobService", "android.permission.BIND_JOB_SERVICE"),
    ("receiver", "androidx.work.impl.diagnostics.DiagnosticsReceiver", "android.permission.DUMP"),
}


def verify_manifest(root):
    assert root.get("package") == EXPECTED["package"]
    assert root.get(ANDROID + "versionCode") == EXPECTED["code"]
    assert root.get(ANDROID + "versionName") == EXPECTED["version"]
    sdk = root.find("uses-sdk")
    assert sdk is not None
    assert sdk.get(ANDROID + "targetSdkVersion") == EXPECTED["target"]
    assert sdk.get(ANDROID + "minSdkVersion") == EXPECTED["minimum"]
    app = root.find("application")
    assert app is not None
    assert app.get(ANDROID + "debuggable", "false") == "false"
    assert app.get(ANDROID + "testOnly", "false") == "false"
    assert app.get(ANDROID + "allowBackup") == "false"
    permissions = {entry.get(ANDROID + "name") for entry in root if entry.tag.startswith("uses-permission")}
    assert not permissions - ALLOWED_PERMISSIONS, sorted(permissions - ALLOWED_PERMISSIONS)
    assert {"android.permission.INTERNET", "com.android.vending.BILLING"} <= permissions

    for element in app:
        name = element.get(ANDROID + "name")
        if element.tag in {"activity", "activity-alias", "receiver", "service", "provider"}:
            if element.get(ANDROID + "exported") == "true":
                protected_review_documents = (
                    element.tag == "provider" and name == "fi.vladi.mynest.review.ReviewSampleDocumentsProvider"
                    and element.get(ANDROID + "authorities") == "fi.vladi.mynest.review-samples"
                    and element.get(ANDROID + "permission") == "android.permission.MANAGE_DOCUMENTS"
                    and element.get(ANDROID + "readPermission") is None
                    and element.get(ANDROID + "writePermission") is None
                    and element.get(ANDROID + "grantUriPermissions") == "true"
                    and [action.get(ANDROID + "name") for action in element.findall("./intent-filter/action")]
                    == ["android.content.action.DOCUMENTS_PROVIDER"]
                )
                assert ((element.tag, name, element.get(ANDROID + "permission")) in ALLOWED_EXPORTED
                        or protected_review_documents), name
        assert name != "androidx.work.impl.foreground.SystemForegroundService"
        assert not element.get(ANDROID + "foregroundServiceType")

    ids = {m.get(ANDROID + "name"): m.get(ANDROID + "value") for m in app.findall("meta-data")}
    ad_id = ids.get("com.google.android.gms.ads.APPLICATION_ID", "")
    assert re.fullmatch(r"ca-app-pub-[0-9]{16}~[0-9]{10}", ad_id)
    assert "3940256099942544" not in ad_id
    assert ids.get("com.google.android.gms.ads.DELAY_APP_MEASUREMENT_INIT") == "true"
    assert ids.get("com.google.android.play.billingclient.version") == "9.2.1"
    print(f"Release manifest: MyNest {EXPECTED['version']} ({EXPECTED['code']}), API {EXPECTED['target']}, no debugging/Android backup, real AdMob app ID")


def elf_alignment(raw, path):
    assert raw[:6] == b"\x7fELF\x02\x01", path
    phoff = struct.unpack_from("<Q", raw, 32)[0]
    entry_size, count = struct.unpack_from("<HH", raw, 54)
    assert entry_size >= 56, path
    aligns = []
    for i in range(count):
        kind, _, offset, vaddr, _, _, _, align = struct.unpack_from("<IIQQQQQQ", raw, phoff + entry_size*i)
        if kind == 1:  # PT_LOAD
            assert align >= 16384 and offset % 16384 == vaddr % 16384, (path, align)
            aligns.append(align)
    assert aligns, path
    return min(aligns)


def verify_native(archive):
    abis = {"arm64-v8a": set(), "x86_64": set()}
    for name in archive.namelist():
        parts = name.split("/")
        if len(parts) != 4 or parts[1] != "lib" or parts[2] not in abis or not name.endswith(".so"):
            continue
        abis[parts[2]].add(parts[3])
        print(f"Packaged 16K ELF: {name} ({elf_alignment(archive.read(name), name)} bytes)")
    for abi, libraries in abis.items():
        assert any("sqlcipher" in name.lower() for name in libraries), (abi, libraries)
        assert any("tess" in name.lower() for name in libraries), (abi, libraries)


if __name__ == "__main__":
    bundle, manifest = sys.argv[1:]
    verify_manifest(ET.parse(manifest).getroot())
    with zipfile.ZipFile(bundle) as archive:
        verify_native(archive)
