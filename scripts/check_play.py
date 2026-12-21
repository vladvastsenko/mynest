"""Preflight checks only; final signed bundle and device tests are separate."""
from pathlib import Path
import re, struct, zipfile
import xml.etree.ElementTree as ET
app=Path("app")
gradle=(app/"build.gradle.kts").read_text()
assert int(re.search(r"targetSdk\s*=\s*(\d+)",gradle)[1])>=36
assert int(re.search(r"compileSdk\s*=\s*(\d+)",gradle)[1])>=36
ns="{http://schemas.android.com/apk/res/android}"
allowed={"android.permission.USE_BIOMETRIC","android.permission.USE_FINGERPRINT","android.permission.INTERNET","android.permission.ACCESS_NETWORK_STATE","com.android.vending.BILLING","android.permission.ACCESS_ADSERVICES_ATTRIBUTION","android.permission.ACCESS_ADSERVICES_TOPICS","android.permission.ACCESS_ADSERVICES_CUSTOM_AUDIENCE","android.permission.CAMERA","android.permission.POST_NOTIFICATIONS","android.permission.RECEIVE_BOOT_COMPLETED","android.permission.WAKE_LOCK","android.permission.VIBRATE","fi.vladi.mynest.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
manifests=list((app/"build/intermediates").glob("merged_manifest*/debug/**/AndroidManifest.xml"))
assert manifests
for p in manifests:
    root=ET.parse(p).getroot()
    permissions={e.get(ns+"name") for e in root if e.tag.startswith("uses-permission")}
    assert not permissions-allowed,(p,permissions-allowed)
    application=root.find("application")
    assert application.get(ns+"allowBackup")=="false"
    for component in application:
        if component.tag in ("activity","activity-alias","receiver","service","provider") and component.get(ns+"exported")=="true":
            name=component.get(ns+"name")
            protected_profile=(component.tag=="receiver" and name=="androidx.profileinstaller.ProfileInstallReceiver" and component.get(ns+"permission")=="android.permission.DUMP")
            protected_work=(component.tag=="service" and name=="androidx.work.impl.background.systemjob.SystemJobService" and component.get(ns+"permission")=="android.permission.BIND_JOB_SERVICE") or (component.tag=="receiver" and name=="androidx.work.impl.diagnostics.DiagnosticsReceiver" and component.get(ns+"permission")=="android.permission.DUMP")
            # Android DocumentsUI discovery requires an exported DocumentsProvider protected by this system permission.
            protected_review_documents=(
                component.tag=="provider" and name=="fi.vladi.mynest.review.ReviewSampleDocumentsProvider"
                and component.get(ns+"authorities")=="fi.vladi.mynest.review-samples"
                and component.get(ns+"permission")=="android.permission.MANAGE_DOCUMENTS"
                and component.get(ns+"readPermission") is None and component.get(ns+"writePermission") is None
                and component.get(ns+"grantUriPermissions")=="true"
                and [action.get(ns+"name") for action in component.findall("./intent-filter/action")]==["android.content.action.DOCUMENTS_PROVIDER"]
            )
            assert name=="fi.vladi.mynest.MainActivity" or protected_profile or protected_work or protected_review_documents,component.attrib
    assert not any(e.get(ns+"foregroundServiceType") for e in application.findall("service"))
    assert not any(e.get(ns+"name")=="androidx.work.impl.foreground.SystemForegroundService" for e in application.findall("service"))
paths=(app/"build/play-runtime-artifacts.txt").read_text().splitlines()
seen=[]
for path in paths:
    with zipfile.ZipFile(path) as archive:
        for name in archive.namelist():
            if not name.endswith(".so") or not any("/"+abi+"/" in "/"+name for abi in ("arm64-v8a","x86_64")): continue
            raw=archive.read(name)
            assert raw[:6]==b"\x7fELF\x02\x01",(path,name)
            phoff=struct.unpack_from("<Q",raw,32)[0]
            entsize,count=struct.unpack_from("<HH",raw,54)
            aligns=[]
            for i in range(count):
                kind,flags,offset,vaddr,_,_,_,align=struct.unpack_from("<IIQQQQQQ",raw,phoff+i*entsize)
                if kind==1:
                    assert align>=16384 and offset%16384==vaddr%16384,(path,name,align)
                    aligns.append(align)
            assert aligns,(path,name)
            seen.append((Path(path).name,name,min(aligns)))
assert any("libsqlcipher" in n for _,n,_ in seen),seen
assert any("tess" in n.lower() for _,n,_ in seen),seen
for item in seen: print("Play 16K dependency:",*item)
print("Play preflight: target API, merged permissions/exported components, native ELF alignment verified; final bundle still required")
