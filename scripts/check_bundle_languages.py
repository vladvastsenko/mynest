"""Require an explicit disabled LANGUAGE split dimension in bundletool dump config."""
import pathlib
import re
import sys

config = pathlib.Path(sys.argv[1]).read_text(encoding="utf-8")
dimensions = re.findall(r"\{([^{}]*)\}", config)
if not any(
    re.search(r'\bvalue"?\s*:\s*"?LANGUAGE\b', entry)
    and re.search(r'\bnegate"?\s*:\s*true\b', entry)
    for entry in dimensions
):
    raise SystemExit("MyNest AAB would not install all UI languages together")
print("MyNest AAB language splitting is disabled")
