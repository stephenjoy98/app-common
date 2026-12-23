"""Draws the settings tree in the other apps (settings-tree-1.png and -2.png here): each app's Settings now, new, and pages inside.

Run in a clone of Pulse, whose drawing helpers it uses. <shots> has each app's `ci-screenshots` branch in a folder of its name:

    python3 <app-common>/docs/design/mock_tree.py <shots> <app-common> && node docs/design/mock.js build/tree1.html <out>.png
"""
import base64
import sys

sys.path.insert(0, "docs/design")
import mock  # noqa: E402
from mock import CHEVRON, group, ic, row, switch, tiles  # noqa: E402
from mock_settings import EXTRA, GAP, NOBODY, go, head, nested  # noqa: E402

SHOTS, COMMON = sys.argv[1:3]
b64 = lambda path: base64.b64encode(open(path, "rb").read()).decode()
FACE = '<div class="face">S</div>'
LOOK = tiles([go("palette", "Look and feel", "Theme, colours, vibration")])


def dock(names, extra=None):
    cells = "".join(f'<div class="{"on" if n == "settings" else ""}">{ic(n, 24, "#E3E3E3" if n == "settings" else "#C4C7C5")}</div>' for n in names)
    side = f'<div class="side">{ic(extra, 24, "#E3E3E3")}</div>' if extra else ""
    return f'<div class="dockrow"><div class="dock in">{cells}</div>{side}</div>'


def tree(app, version, blocks, bar, account=""):
    parts = ([tiles([account])] if account else []) + [LOOK] + [tiles(b) for b in blocks]
    parts.append(tiles([go("system_update", "Updates", f"Version {version} · up to date"), go("info", f"About {app}", "Features, changelog, more apps")]))
    return '<h1 style="margin-top:44px">Settings</h1>' + GAP.join(parts) + bar


now = lambda folder, name: f'<img class="now" src="data:image/png;base64,{b64(f"{SHOTS}/{folder}/{name}.png")}">'
who = '<div class="bar">' + ic("arrow_back") + '</div><div class="who"><div class="face big2">S</div><div class="t">Your name</div><div class="s">you@gmail.com</div></div>'
signed = lambda inside: row(FACE, "Your name", inside, CHEVRON)

ticker = tree("Location Ticker", "2.80.0", [
    [go("my_location", "Recording", "Automatic · high accuracy, places, battery"), go("map", "Map and trips", "Routes, travel modes, kilometres"), go("auto_awesome", "Insights", "Who writes them")],
    [go("lock", "Permissions and data", "Location, export, delete")]], dock(["place", "date_range", "settings"], "play_arrow"), signed("Profile, friends, insights, backup"))
ticker_recording = nested("Recording", tiles([
    row(ic("my_location"), "Automatic interval", "Chooses how often from your movement", switch()), row(ic("place"), "High accuracy (GPS)", "Precise points, more battery", switch())]) + GAP + tiles([
    go("home", "Places", "Home, work and others where recording slows down"), go("battery_charging_full", "Battery", "Profiles, and how much was used")]))
way = tree("Waypoint", "1.20.0", [[go("map", "Map", "Found items shown"), go("check_circle", "Your progress", "Save to a file, import, start again")]], dock(["map", "checklist", "settings"], "search"), signed("Backup"))
way_progress = nested("Your progress", tiles([
    row(ic("file_upload"), "Save progress to a file", "Every game, as a file you can keep or move"), row(ic("file_download"), "Import progress", "From a Waypoint file, or GTAVIMap's"),
    row(ic("restore"), "Start GTA VI again", "Un-tick everything in this game")]))
tool = tree("Toolkit", "0.8.0", [[go("cleaning_services", "Link cleaner", "What gets removed, history and recap")]], dock(["handyman", "settings"]))
tool_link = nested("Link cleaner", tiles([
    go("shield", "What gets removed", "Trackers, affiliate tags, redirects"), go("link", "Change links", "FxBluesky, short YouTube, Amazon tag"), go("rule", "Rules", "ClearURLs list, your own rules")]) + GAP + tiles([
    go("history", "History and recap", "What's kept, community recap, clear"), go("content_paste", "When a link is cleaned", "Pop-up, clean when Toolkit opens")]))
copi = tree("Mycopi", "1.7.0", [[go("category", "Pictures", "Auto style, first letter, 1080 × 1080"), go("backup", "Backed-up photos", "On · restore")]], dock(["contacts", "settings"]))
copi_pictures = nested("Pictures", tiles([
    row(ic("category"), "Style", "Auto (shapes or pixels, per contact)"), row(ic("text_fields"), "Letters", "First letter"), row(ic("photo_size_select_large"), "Picture size", "1080 × 1080")]))
cook = tree("Cookbook Recipes", "1.5.0", [], dock(["menu_book", "settings"]), signed("Backup"))
cook_account = who + tiles([go("backup", "Backup", "Last backup today, 18:02")]) + GAP + tiles([row(ic("person"), "Sign out", "Recipes stay on this phone")])
lab = tree("Confetti Lab", "1.2.0", [], dock(["celebration", "settings"]))
lab_look = nested("Look and feel", tiles([
    '<div style="padding:16px"><div class="b" style="margin-bottom:12px">Theme</div>' + group(["Light", "Dark", "System"], 2) + "</div>", row(ic("palette"), "Colours from wallpaper", "", switch()),
    row(ic("ac_unit"), "Winter", "Snow falls and settles on the cards, Dec to Feb", switch()), row(ic("auto_awesome"), "Material expressive", "Rounder shapes and livelier motion", switch()),
    row(ic("touch_app"), "Vibration", "A different buzz for each kind of action", switch())]))

CSS = EXTRA + '''.now{position:absolute;left:0;top:0;width:412px;height:892px;object-fit:cover;object-position:top}.dockrow{position:absolute;bottom:22px;left:0;right:0;display:flex;justify-content:center;gap:10px}
.dock.in{position:static;transform:none}.side{width:64px;height:64px;border-radius:32px;background:#282A2C;display:grid;place-items:center;box-shadow:0 6px 18px #000a}.tile .s{white-space:normal}'''

NOTE = "Same order everywhere: account, Look and feel, the app's own sections, then Updates and About. Names and versions are examples."
if __name__ == "__main__":
    mock.logo = b64(f"{COMMON}/common/src/main/assets/apps/icons/location-ticker.png")
    mock.sheet("The settings tree in the other apps, 1 of 2", NOTE, [
        ("Location Ticker: now", "Eleven sections in four groups", now("heat-map", "06-settings")), ("Location Ticker: new", "Eight rows, nothing removed but one choice", ticker), ("› Recording", "Places and Battery open from here", ticker_recording),
        ("Waypoint: now", "Everything on one page", now("waypoint", "13-settings")), ("Waypoint: new", "Backup is behind your account", way), ("› Your progress", "Save, import and start again", way_progress),
        ("Toolkit: now", "", now("toolkit", "17-settings")), ("Toolkit: new", "No account, so Look and feel is first", tool), ("› Link cleaner", "Its long page becomes five short ones", tool_link)], "build/tree1.html", CSS)
    mock.logo = b64(f"{COMMON}/common/src/main/assets/apps/icons/mycopi.png")
    mock.sheet("The settings tree in the other apps, 2 of 2", NOTE, [
        ("Mycopi: now", "", now("mycopi", "14-settings")), ("Mycopi: new", "Pictures and backed-up photos", copi), ("› Pictures", "Style, letters and size", copi_pictures),
        ("Cookbook Recipes: now", "", now("recipes", "17-settings")), ("Cookbook Recipes: new", "Four rows", cook), ("› Your account", "Backup and signing out", cook_account),
        ("Confetti Lab: now", "", now("konfetti-library-demo", "20-settings")), ("Confetti Lab: new", "Three rows", lab), ("› Look and feel", "This page is the same in every app", lab_look)], "build/tree2.html", CSS)
