import sys, zipfile, collections
from pathlib import Path
p=Path(sys.argv[1])
groups=collections.defaultdict(int)
with zipfile.ZipFile(p) as z:
    for f in z.infolist():
        n=f.filename
        key=("OCR models" if n.startswith("assets/tessdata/") else
             "/".join(n.split("/")[:2]) if n.startswith("lib/") else
             "DEX" if n.endswith(".dex") else "Resources" if n.startswith("res/") or n=="resources.arsc" else "Other")
        groups[key]+=f.compress_size
    assert {f.filename.split("/")[1] for f in z.infolist() if f.filename.startswith("lib/") and f.filename.endswith(".so")}=={"arm64-v8a"}
    assert len([f for f in z.infolist() if f.filename.startswith("assets/tessdata/") and f.filename.endswith(".traineddata")])==4
print(f"APK: {p.stat().st_size} bytes ({p.stat().st_size/1024/1024:.2f} MiB)")
for k,v in sorted(groups.items(),key=lambda x:-x[1]): print(f"{k}: {v/1024/1024:.2f} MiB")
