#!/usr/bin/env python3
"""Prints where every app stands next to app-common, live from GitHub, so no list of versions has to be kept by hand.

    python3 -I tools/app_versions.py

    app-common main is 93163df
    App              Main    Beta             Stable  app-common  Behind  Open pull requests
    Location Ticker  2.86.0  2.86.0-beta.312  2.82.0  2d4e7b8     7       -

"Behind" counts the commits on app-common's main that the app's submodule doesn't have yet (0 = up to date). A new app gets
a line in APPS. Uses the gh CLI, which has to be signed in to the repositories; an app it can't read says so.
"""
import base64
import re
import subprocess
import json
from concurrent.futures import ThreadPoolExecutor

OWNER = "stephenjoy98"
COMMON = f"{OWNER}/app-common"
APPS = [
    ("Location Ticker", "heat-map"),
    ("Toolkit", "toolkit"),
    ("Waypoint", "waypoint"),
    ("Mycopi", "mycopi"),
    ("Cookbook Recipes", "recipes"),
    ("Pulse", "pulse"),
    ("MedicRx", "medic-rx"),
    ("Confetti Lab", "konfetti-library-demo"),
    ("Package", "peek-fork"),
]


def gh(path):
    return json.loads(subprocess.run(["gh", "api", path], check=True, capture_output=True, text=True).stdout)


def row(app):
    """One app's line: what its main branch, releases and submodule say."""
    name, repo = app
    base = f"repos/{OWNER}/{repo}"
    try:
        properties = base64.b64decode(gh(f"{base}/contents/gradle.properties")["content"]).decode()
        version = re.search(r"^appVersion=(.+)$", properties, re.M)
        common = gh(f"{base}/contents/app-common")["sha"]
        releases = [r for r in gh(f"{base}/releases?per_page=30") if not r["draft"]]
        beta = next((r["tag_name"].lstrip("v") for r in releases if r["prerelease"]), "-")
        stable = next((r["tag_name"].lstrip("v") for r in releases if not r["prerelease"]), "-")
        behind = gh(f"repos/{COMMON}/compare/{common}...main")["ahead_by"]
        pulls = ", ".join(f"#{p['number']} {p['title']}" for p in gh(f"{base}/pulls?state=open"))
        return [name, version.group(1).strip() if version else "?", beta, stable, common[:7], str(behind), pulls or "-"]
    except subprocess.CalledProcessError as e:
        return [name, "can't read: " + (e.stderr.strip().splitlines() or ["unknown"])[-1][:80], "", "", "", "", ""]


def main():
    head = gh(f"repos/{COMMON}/commits/main")["sha"]
    print(f"app-common main is {head[:7]}")
    with ThreadPoolExecutor(4) as pool:
        rows = list(pool.map(row, APPS))
    table = [["App", "Main", "Beta", "Stable", "app-common", "Behind", "Open pull requests"]] + rows
    widths = [max(len(r[i]) for r in table if r[2] or i == 0) for i in range(6)]
    for r in table:
        print("  ".join([c.ljust(w) for c, w in zip(r, widths)] + [r[6]]).rstrip())


if __name__ == "__main__":
    main()
