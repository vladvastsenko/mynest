"""Pin all OCR model digests; bundle only four models in the APK."""
import hashlib
from pathlib import Path
import subprocess
import sys
import tempfile
import shutil
import json

REV = "65727574dfcd264acbb0c3e07860e4e9e9b22185"
LANGS = "eng fin rus est swe nor dan deu fra spa ita pol lit lav nld por ces slk hun ron bul hrv slv ell ukr".split()
BUNDLED = {"eng", "fin", "rus", "est"}
out = Path(sys.argv[1]).resolve()
out.mkdir(parents=True, exist_ok=True)
target = out / "tessdata"
target.mkdir(exist_ok=True)
lock = out / "ocr-models.json"
def valid():
    try:
        meta = json.loads(lock.read_text())
        return (meta["revision"] == REV and set(meta["sha256"]) == set(LANGS) and set(meta["size"]) == set(LANGS)
                and set(meta["bundled"]) == BUNDLED and {p.stem for p in target.glob("*.traineddata")} == BUNDLED
                and (out / "tessdata-LICENSE").is_file() and all(
            hashlib.sha256((target / (lang+".traineddata")).read_bytes()).hexdigest() == meta["sha256"][lang] for lang in BUNDLED))
    except (OSError, ValueError, KeyError):
        return False
if not valid():
    with tempfile.TemporaryDirectory() as temp:
        path = Path(temp)
        subprocess.run(["git","init","-q",temp],check=True)
        subprocess.run(["git","-C",temp,"remote","add","origin","https://github.com/tesseract-ocr/tessdata_fast.git"],check=True)
        subprocess.run(["git","-C",temp,"fetch","--depth=1","origin",REV],check=True)
        actual = subprocess.check_output(["git","-C",temp,"rev-parse","FETCH_HEAD"],text=True).strip()
        assert actual == REV, actual
        hashes = {}
        sizes = {}
        for old in target.glob("*.traineddata"):
            old.unlink()
        for lang in LANGS:
            name = lang+".traineddata"
            raw = subprocess.check_output(["git","-C",temp,"show",REV+":"+name])
            assert len(raw) > 10000, lang
            if lang in BUNDLED:
                (target/name).write_bytes(raw)
            hashes[lang] = hashlib.sha256(raw).hexdigest()
            sizes[lang] = len(raw)
        (out/"tessdata-LICENSE").write_bytes(subprocess.check_output(["git","-C",temp,"show",REV+":LICENSE"]))
        lock.write_text(json.dumps({"revision":REV,"sha256":hashes,"size":sizes,"bundled":sorted(BUNDLED)},sort_keys=True,indent=2))
assert valid()
print(f"Verified {len(LANGS)} pinned OCR models; bundled {len(BUNDLED)} at {REV}")
