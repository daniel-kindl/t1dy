#!/usr/bin/env python3
"""Prints the figures of a whole P2 attempt log, plugged-in time included.

background-summary ends a run at the plug-in, so it cannot describe a run that
was on power. Usage: background-full-log.py ATTEMPTS_JSONL
"""

import json
import sys
from collections import Counter

LATE_MS = 120_000


def main(path: str) -> None:
    with open(path, encoding="utf-8") as log:
        records = [json.loads(line) for line in log if line.strip()]
    attempts = [r for r in records if r["event"] == "attempt"]
    results = {r["slot"]: r for r in records if r["event"] == "result"}
    lost = [a for a in attempts if a["slot"] not in results]
    fetched = sorted(r["time"] for r in results.values() if r["ok"])
    end = max(r["time"] for r in records)
    marks = [records[0]["time"], *fetched, end]
    stretches = sum(
        a["slot"] not in results and (i == 0 or attempts[i - 1]["slot"] in results)
        for i, a in enumerate(attempts)
    )
    print(f"slots: {attempts[-1]['slot'] + 1}, attempts: {len(attempts)}")
    print(f"on time: {sum(a['time'] - a['planned'] <= LATE_MS for a in attempts)}")
    print(f"results: {dict(Counter(r['kind'] for r in results.values()))}")
    print(f"no result: {len(lost)} in {stretches} stretches")
    print(f"screen on: {sum(a['interactive'] for a in attempts)}, of these no result: {sum(a['interactive'] for a in lost)}")
    print(f"longest gap: {max(b - a for a, b in zip(marks, marks[1:])) / 60_000:.0f} min")
    for boot in (r["time"] for r in records if r["event"] == "boot"):
        after = [t for t in fetched if t > boot]
        print(f"boot to first fetch: {(after[0] - boot) / 60_000:.1f} min" if after else "no fetch after boot")
    print(f"first plugged slot: {next((a['slot'] for a in attempts if a['plugged']), None)}")
    print(f"in Doze: {sum(a['idle'] or a['lightIdle'] for a in attempts)}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    main(sys.argv[1])
