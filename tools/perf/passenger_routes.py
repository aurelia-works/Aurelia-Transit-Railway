#!/usr/bin/env python3
"""Compare exact PassengerRoutes source against a chosen Git base (JDK 17+, no Gradle or game)."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = Path("fabric/src/main/java/org/mtr/mod/passenger")
ROUTES = PACKAGE / "PassengerRoutes.java"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", help="Baseline Git revision")
    parser.add_argument("--java-home", type=Path, default=os.environ.get("JAVA_HOME"))
    args = parser.parse_args()
    java_home = args.java_home
    def binary(name):
        return str(java_home / "bin" / (name + (".exe" if os.name == "nt" else ""))) if java_home else name
    base = subprocess.check_output(["git", "rev-parse", "--verify", args.base + "^{commit}"], cwd=ROOT, text=True).strip()
    before = subprocess.check_output(["git", "show", f"{base}:{ROUTES.as_posix()}"], cwd=ROOT, text=True)
    with tempfile.TemporaryDirectory(prefix="atr-route-bench-") as temp:
        temp = Path(temp)
        renamed = temp / "PassengerRoutesBefore.java"
        renamed.write_text(re.sub(r"\bPassengerRoutes\b", "PassengerRoutesBefore", before), encoding="utf-8")
        sources = [renamed, ROOT / ROUTES, ROOT / PACKAGE / "PassengerNetwork.java", ROOT / PACKAGE / "PassengerDemand.java", Path(__file__).with_name("PassengerRoutesBench.java")]
        subprocess.run([binary("javac"), "--release", "17", "-d", str(temp), *map(str, sources)], check=True)
        print(f"Baseline {base}; candidate from {ROOT.name} checkout", flush=True)
        subprocess.run([binary("java"), "-Xms512m", "-Xmx1300m", "-cp", str(temp), "PassengerRoutesBench"], check=True)


if __name__ == "__main__":
    main()
