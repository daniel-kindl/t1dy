#!/usr/bin/env python3
"""Matches the lost fetches of a P2 run with the times Android killed the app.

Usage: background-anr.py RUN_DIR
RUN_DIR holds attempts.jsonl, logcat.txt (adb logcat -d -v epoch) and
anr-dropbox.txt (adb shell dumpsys dropbox --print data_app_anr).
"""

import json
import re
import sys
from pathlib import Path

PACKAGE = "org.t1dy.prototype.background"


def main(run: Path) -> None:
    records = [json.loads(line) for line in (run / "attempts.jsonl").read_text().splitlines() if line.strip()]
    logged = {r["slot"] for r in records if r["event"] == "result"}
    log = (run / "logcat.txt").read_text(errors="replace")
    log_start = float(re.search(r"^\s*(\d{10}\.\d+)", log, re.M)[1])
    kill = rf"^\s*(\d+\.\d+).*Killing \d+:{re.escape(PACKAGE)}.*bg anr"
    kills = [float(m[1]) for m in re.finditer(kill, log, re.M)]
    lost = [r["time"] / 1000 for r in records if r["event"] == "attempt" and r["slot"] not in logged]
    covered = [t for t in lost if t > log_start]
    delays = [min((k - t for k in kills if k > t), default=float("inf")) for t in covered]
    matched = [d for d in delays if d < 70]
    print(f"lost fetches: {len(lost)}, in the system log's period: {len(covered)}")
    delay = f", {min(matched):.1f} to {max(matched):.1f} s after the attempt" if matched else ""
    print(f"of these killed as a broadcast ANR: {len(matched)}{delay}")
    entries = re.split(r"={10,}", (run / "anr-dropbox.txt").read_text(errors="replace"))
    found = (re.search(r'"attempt-\d+".*?(?=\n\n|\n"|\Z)', e, re.S) for e in entries if PACKAGE in e)
    threads = [m[0] for m in found if m]
    print(f"saved ANR traces: {len(threads)}, blocked in connect: {sum('PlainSocketImpl.socketConnect' in t for t in threads)}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(Path(sys.argv[1]))
