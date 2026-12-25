"""Build the Android release using a local key, or install that key in Actions."""
import base64
import os
from pathlib import Path
import subprocess
import sys

root = Path(__file__).resolve().parents[1]
signing = root / ".build" / "signing"
key = signing / "scanraum.p12"
password = (signing / "password").read_text().strip()
if sys.argv[1:] == ["--configure-actions"]:
    for name, value in (("SCAN_PASSWORD", password.encode()),
                        ("SCAN_P12", base64.b64encode(key.read_bytes()))):
        subprocess.run(["gh", "secret", "set", name, "--repo", "terminator40882/3d_scanner"],
                       input=value, check=True)
else:
    subprocess.run(["./gradlew", "assembleRelease"], cwd=root, check=True,
                   env=dict(os.environ, SCAN_KEY=str(key), SCAN_PASSWORD=password))
