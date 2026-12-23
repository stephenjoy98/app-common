"""Draws the account and backup pages, the same in every app with an account (account-and-backup.png here).

Run in a clone of Pulse, whose drawing helpers it uses. <shots> has ticker-account.png and pulse-backup.png from the emulator:

    python3 <app-common>/docs/design/mock_account.py <shots> <app-common> && node docs/design/mock.js build/account.html <out>.png
"""
import base64
import sys

sys.path.insert(0, "docs/design")
import mock  # noqa: E402
from mock import group, ic, row, switch, tiles  # noqa: E402
from mock_settings import EXTRA, GAP, go  # noqa: E402

SHOTS, COMMON = sys.argv[1:3]
b64 = lambda path: base64.b64encode(open(path, "rb").read()).decode()
now = lambda name: f'<img class="now" src="data:image/png;base64,{b64(f"{SHOTS}/{name}.png")}">'
BLUE, AMBER, MAGENTA, GREY, GREEN = "#2B7FFF", "#E8A33D", "#E935E0", "#8A8A8A", "#43A047"


def account(blocks, stays, face="S", name="Your name", sub="you@gmail.com"):
    end = row(ic("logout"), "Sign out", f"{stays} on this phone") if stays else row(ic("person"), "Sign in with Google", "To back up your history and add friends")
    return (f'<div class="bar">{ic("arrow_back")}</div><div class="who"><div class="face big2">{face}</div><div class="t">{name}</div><div class="s">{sub}</div></div>'
            + GAP.join(tiles(b) for b in blocks) + GAP + tiles([end]))


def toggle(title, sub, on=True):
    return f'<div class="tog"><div class="grow"><div class="b">{title}</div><div class="s">{sub}</div></div>{switch(on)}</div>'


def usage(title, parts, lines):
    """A heading, a bar of (colour, label, value, share of the bar) with its key, then the lines under it."""
    bar = "".join(f'<i style="width:{w}%;background:{c}"></i>' for c, _, _, w in parts)
    keys = "".join(f'<div class="key"><i style="background:{c}"></i><span class="grow">{l}</span><span class="s">{v}</span></div>' for c, l, v, _ in parts)
    return f'<div class="lab">{title}</div><div class="use">{bar}</div>{keys}<div class="b" style="margin-top:10px">{lines[0]}</div><div class="s" style="margin-top:6px">{lines[1]}</div>'


def backup(app, held, more, phone, uses, cloud, about, delete=False):
    return (f'<div class="tall"></div><div class="bar">{ic("arrow_back")}</div><h1 class="sub1">Backup</h1><div class="s in">Backing up to you@gmail.com. Only you can see your backup.</div>'
            f'<div class="card"><div class="ct">Backup</div><div class="s">Last backup: 07:03{held}</div><div class="btns"><div class="btn">Back up now</div><div class="btn line2">Restore…</div></div><hr>'
            + toggle("Back up automatically", "Once a day when online") + '<div class="lab">Frequency</div>' + group(["6 hours", "12 hours", "Daily", "Weekly"], 2).replace(ic("check", 18, "#1B1B1B"), "")
            + ("<hr>" + "".join(toggle(*m) for m in more) if more else "") + "</div>"
            + '<div class="card" style="margin-top:12px"><div class="ct">Storage</div>'
            + usage("On this phone", phone + [(GREY, "Other apps and system", "354 GB", 74)], [f"{app} uses {uses} in all.", "112 GB free of 466 GB on the phone."])
            + '<div style="height:10px"></div>' + usage("In the cloud", cloud, [f"About {about} in all.", "Of the free 1 GB."]) + "</div>"
            + (GAP + tiles([row(ic("delete"), "Delete the backup…", "Nothing on this phone changes")]) if delete else "") + '<div style="height:28px"></div>')


LAST = go("backup", "Backup", "Last backup: 07:03")
own = [go("account_circle", "Profile", "Your stats and the places you've explored"), go("group", "Friends", "Compare routes and explored areas"), go("insights", "Insights", "Steps and write-ups about your travels")]
ticker = account([own, [LAST]], "History stays")
ticker_out = account([own, [go("backup", "Backup", "Sign in to back up")]], None, ic("person", 40, "#E3E3E3"), "Not signed in", "Everything stays on this phone")
ticker_backup = backup("Location Ticker", "", [], [(BLUE, "Your history", "45.4 MB", 1), (AMBER, "Map and picture cache", "72.6 MB", 1), (MAGENTA, "Other app files", "77.6 MB", 1)], "195 MB",
                       [(GREEN, "Backup", "24.2 MB", 2.4), (BLUE, "Routes shared with friends", "708 KB", 1)], "24.9 MB")
pulse_backup = backup("Pulse", " · 48,210 touches", [("Only on Wi-Fi", "Also for loading your other devices' counts"), ("Include key counts", "Off: they stay on this phone", False), ("Include times and battery", "Off: they stay on this phone", False)],
                      [(BLUE, "Your counts", "1.4 MB", 1), (MAGENTA, "Other app files", "31 MB", 1)], "32.4 MB", [(GREEN, "This phone", "0.4 MB", 1), (BLUE, "Other devices", "0.2 MB", 1)], "0.6 MB", True)
cook = account([[LAST]], "Recipes stay")
cook_backup = backup("Cookbook Recipes", " · 38 recipes", [("Back up pictures and originals", "Photos, screenshots, PDFs and saved pages too"), ("Only on Wi-Fi", "Pictures wait for Wi-Fi; recipes use any connection")],
                     [(BLUE, "Recipes", "212 KB", 1), (AMBER, "Pictures", "18.4 MB", 1), (MAGENTA, "Originals", "26.1 MB", 1)], "44.7 MB", [(GREEN, "Backup", "41 MB", 4)], "41 MB")
way_backup = backup("Waypoint", " · 312 items ticked off", [], [(BLUE, "Your progress", "64 KB", 1), (AMBER, "Map and picture cache", "148 MB", 1), (MAGENTA, "Other app files", "52 MB", 1)], "200 MB",
                    [(GREEN, "Backup", "48 KB", 1)], "48 KB")

CSS = EXTRA + '''.now{position:absolute;left:0;top:0;width:412px;height:892px;object-fit:cover;object-position:top}.ph:has(.tall){height:auto;min-height:892px}.tile .s{white-space:normal}.in{margin:-6px 8px 14px}
.who{margin-top:26px}.ct{font-size:18px;font-weight:600;margin-bottom:4px}.btns{display:flex;gap:8px;margin:14px 0 0}.btn{height:44px;border-radius:22px;padding:0 24px;display:grid;place-items:center;background:#E3E3E3;color:#1B1B1B;font-size:15px;font-weight:600}.line2{background:none;color:#E3E3E3;border:1.5px solid #444746}
hr{border:0;border-top:1px solid #444746;margin:16px 0 10px}.tog{display:flex;align-items:center;gap:14px;padding:7px 0}.lab{font-size:15px;font-weight:600;margin:12px 0 8px}.use{height:12px;border-radius:6px;background:#474747;display:flex;overflow:hidden;margin-bottom:12px}.key{display:flex;align-items:center;gap:10px;margin:5px 0;font-size:15px}.key i{width:11px;height:11px;border-radius:6px}.card .group .on{border-radius:22px!important}'''

if __name__ == "__main__":
    mock.logo = b64(f"{COMMON}/common/src/main/assets/apps/icons/location-ticker.png")
    mock.sheet("Account and backup, the same in every app", "Account as in Pulse, backup as in Location Ticker, both from app-common. All numbers are made up.", [
        ("Location Ticker account: now", "Its own style, with a title and one card", now("ticker-account")), ("Location Ticker account: new", "Pulse's format; your ID stays on Friends", ticker), ("Location Ticker account: signed out", "Sign in takes the place of Sign out", ticker_out),
        ("Pulse backup: now", "Tiles, and only once a day", now("pulse-backup")), ("Pulse backup: new", "Two cards, choice of how often; Delete is last", pulse_backup), ("Location Ticker backup: new", "As now, on the shared page", ticker_backup),
        ("Cookbook Recipes account", "Waypoint's is the same", cook), ("Cookbook Recipes backup: new", "Its own two switches under Frequency", cook_backup), ("Waypoint backup: new", "Storage in MB instead of items ticked off", way_backup)], "build/account.html", CSS)
