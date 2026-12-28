#!/usr/bin/env python3
"""Prints a GitHub Actions run's progress as a bar with a time left, for progress updates in chat.

    python3 -I tools/ci_progress.py <owner/repo> <commit sha or branch>

    `▰▰▰▰▰▰▰▰▰▰▰▱▱▱▱▱▱▱▱▱` 57% · about 4 min left (done ~8:31 AM)
      ✓ build 2m05s · ✓ unit-tests 1m58s · … emulator (links) 3m30s · …

The backticks give the bar a background in chat; it has 20 blocks, 5% each. How long a run takes is learned from the repository's last successful runs of the same workflow on work branches
(the median); the bar is elapsed time against that, capped at 99% until every job has finished. Uses the gh CLI.

The time it will be done is in this machine's time zone, and says "UTC" where that is UTC. Cloud machines are, so put the
person's own zone in front, to match the clock on their phone: TZ=<Area/City> python3 -I tools/ci_progress.py …
"""
import json
import statistics
import subprocess
import sys
from datetime import datetime, timedelta, timezone


BLOCKS = 20


def gh(path):
    return json.loads(subprocess.run(["gh", "api", path], check=True, capture_output=True, text=True).stdout)


def when(s):
    return datetime.fromisoformat(s.replace("Z", "+00:00")) if s else None


def length(seconds):
    m, s = divmod(int(seconds), 60)
    return f"{m}m{s:02d}s" if m else f"{s}s"


def clock(t):
    """The time of day in the local time zone, like 8:31 AM."""
    local = t.astimezone()
    return f"{local:%I:%M %p}".lstrip("0") + (" UTC" if local.tzname() == "UTC" else "")


def main():
    repo, ref = sys.argv[1], sys.argv[2]
    now = datetime.now(timezone.utc)
    jobs = gh(f"repos/{repo}/commits/{ref}/check-runs?per_page=100")["check_runs"]
    if not jobs:
        print(f"`{'▱' * BLOCKS}` 0% · CI hasn't started yet")
        return
    start = min(when(j["started_at"]) for j in jobs if j["started_at"])
    # Typical length: median of recent successful runs that ran more than a build (work-branch runs).
    runs = gh(f"repos/{repo}/actions/runs?status=success&per_page=20")["workflow_runs"]
    lengths = [(when(r["updated_at"]) - when(r["run_started_at"])).total_seconds() for r in runs
               if r["head_branch"] != r["repository"].get("default_branch", "main")]
    typical = statistics.median(lengths) if lengths else 600
    done = all(j["status"] == "completed" for j in jobs)
    elapsed = ((max(when(j["completed_at"]) for j in jobs) if done else now) - start).total_seconds()
    share = 1.0 if done else min(elapsed / typical, 0.99)
    filled = int(share * BLOCKS)
    bar = "▰" * filled + "▱" * (BLOCKS - filled)
    if done:
        failed = [j["name"] for j in jobs if j["conclusion"] not in ("success", "skipped", "neutral")]
        tail = f"finished in {length(elapsed)}" + (f" · failed: {', '.join(failed)}" if failed else " · all green")
    else:
        left = max(typical - elapsed, 30)
        tail = f"about {max(round(left / 60), 1)} min left (done ~{clock(now + timedelta(seconds=left))})"
    print(f"`{bar}` {int(share * 100)}% · {tail}")
    marks = {"success": "✓", "skipped": "–", "failure": "✗", "cancelled": "⊘"}
    parts = []
    for j in sorted(jobs, key=lambda j: j["name"]):
        took = (when(j["completed_at"]) or now) - when(j["started_at"]) if j["started_at"] else timedelta()
        mark = marks.get(j["conclusion"], "…") if j["status"] == "completed" else "…"
        parts.append(f"{mark} {j['name']} {length(took.total_seconds())}")
    print("  " + " · ".join(parts))


if __name__ == "__main__":
    main()
