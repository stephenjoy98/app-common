"""Draws the Backup page with the backup in the person's own Google Drive, and the move from Firestore (google-drive-backup.png).

Run in a clone of Pulse, like mock_account.py, whose page it changes:

    python3 <app-common>/docs/design/mock_drive.py - <app-common> && node docs/design/mock.js build/drive.html <out>.png
"""
import mock_account as old
from mock_account import AMBER, BLUE, COMMON, CSS, GAP, GREEN, GREY, MAGENTA, b64, backup, group, ic, mock, row, tiles, toggle, usage

mock.ICONS = f"{COMMON}/common/src/main/res/drawable/ic_%s.xml"  # Pulse's own copy may be older.
DARK = "#1B1B1B"
PHONE = [(BLUE, "Your progress", "64 KB", 1), (AMBER, "Map and picture cache", "148 MB", 1), (MAGENTA, "Other app files", "52 MB", 1), (GREY, "Other apps and system", "354 GB", 74)]
DELETE = row(ic("delete"), "Delete the backup…", "Nothing on this phone changes")


def page(intro, *cards, below=(), over=""):
    return (f'<div class="tall"></div><div class="bar">{ic("arrow_back")}</div><h1 class="sub1">Backup</h1><div class="s in">{intro}</div>'
            + "".join(f'<div style="margin-bottom:12px">{c}</div>' for c in cards) + (tiles(below) if below else "") + '<div style="height:28px"></div>' + over)


def card(title, body, cls=""):
    return f'<div class="card {cls}" style="margin:0"><div class="ct">{title}</div>{body}</div>'


def buttons(main, second=None, off=False):
    return f'<div class="btns{" off" if off else ""}"><div class="btn">{main}</div>' + (f'<div class="btn line2">{second}</div>' if second else "") + "</div>"


def controls(status, extra="", off=False):
    return card("Backup", f'<div class="s">{status}</div>' + buttons("Back up now", "Restore…", off) + extra + "<hr>" + toggle("Back up automatically", "Once a day when online")
                + '<div class="lab">Frequency</div>' + group(["6 hours", "12 hours", "Daily", "Weekly"], 2).replace(ic("check", 18, DARK), ""))


def storage(app="Waypoint", held="48 KB", phone=PHONE, uses="200 MB", other=("9.2 GB", 61), free="5.8 GB free of 15 GB in your Google storage.", shared=None, full=False):
    drive = usage("In your Google storage", [(GREEN, f"{app}'s backup", held, 1), (GREY, "Everything else", *other)], [f"{app} uses {held}.", free])
    if full:
        drive = drive.replace('<div class="s" style="margin-top:6px">', '<div class="s bad" style="margin-top:6px">')
    return card("Storage", usage("On this phone", phone, [f"{app} uses {uses} in all.", "112 GB free of 466 GB on the phone."]) + '<div style="height:10px"></div>' + drive
                + (f'<div style="height:10px"></div><div class="lab">Shared with friends</div><div class="key"><i style="background:{BLUE}"></i><span class="grow">{shared[0]}</span><span class="s">{shared[1]}</span></div><div class="s" style="margin-top:6px">Kept online by Location Ticker, so your friends can see them.</div>' if shared else ""))


def step(state, text):
    icon = {"done": ic("check_circle", 20, "#E3E3E3"), "busy": '<div class="spin"></div>', "next": ic("radio_button_unchecked", 20, "#8E918F")}[state]
    return f'<div class="step {state}">{icon}<span>{text}</span></div>'


BADGE = '<span class="new">NEW</span>'
DRIVE = "Backing up to your Google Drive, you@gmail.com. Only Waypoint can open this backup."
before = backup("Waypoint", " · 312 items ticked off", [], PHONE[:3], "200 MB", [(GREEN, "Backup", "48 KB", 1)], "48 KB")
offer = page("Backing up to you@gmail.com. Only you can see your backup.",
             card(f'Use your own Google Drive{BADGE}', '<div class="s">Your backup moves to your own Google storage. Waypoint can only open its own folder there, not your other files.</div>' + buttons("Move to Drive", "Not now"), "hi"),
             controls("Last backup: 07:03 · 312 items ticked off"), storage().split('<div style="height:10px">')[0] + '<div style="height:10px"></div>'
             + usage("In the cloud", [(GREEN, "Backup", "48 KB", 1)], ["About 48 KB in all.", "Of the free 1 GB."]) + "</div>")
moving = page("Backing up to you@gmail.com. Only you can see your backup.",
              card("Moving to Google Drive", step("done", "Google Drive allowed") + step("busy", "Copying your backup") + step("next", "Checking the copy")
                   + '<div class="prog"><i style="width:55%"></i></div><div class="s">You can leave this page. The old backup stays until you delete it.</div>', "hi"),
              controls("Last backup: 07:03 · 312 items ticked off", off=True))
after = page(DRIVE, controls("Last backup: 07:04 · 312 items ticked off"), storage(),
             below=[row(ic("auto_delete"), "Delete the old backup…", "Still kept from before the move · 48 KB"), DELETE])
confirm = page(DRIVE, controls("Last backup: 07:04 · 312 items ticked off"), storage(),
               over=f'<div class="dim"></div><div class="dlg">{ic("auto_delete", 26, "#E3E3E3")}<div class="t">Delete the old backup?</div><p>Your backup is in your Google Drive now, checked today at 07:04.</p><p>Update Waypoint on your other phones first: older versions only know the old backup.</p><div class="ends"><span>Keep it</span><span class="bad">Delete</span></div></div>')
first = page("Your backup goes to your own Google Drive, you@gmail.com.",
             card("Allow Google Drive", '<div class="s">Google asks you once. Waypoint can only open its own folder there, not your other files.</div>' + buttons("Continue")),
             storage().split('<div style="height:10px">')[0] + "</div>")
full = page(DRIVE, card(f'<span class="ci">{ic("error", 22, "#F2B8B5")}Your Google storage is full</span>', '<div class="s">The last backup, on Sunday, is safe. New ones wait until there is room.</div>' + buttons("Free up space", "Try again"), "err"),
            controls("Last backup: Sunday, 07:02 · 298 items ticked off"), storage(other=("15 GB", 99), free="0 B free of 15 GB in your Google storage.", full=True))
gone = page("Your backup goes to your own Google Drive, you@gmail.com.",
            card(f'<span class="ci">{ic("error", 22, "#F2B8B5")}Google Drive isn\'t allowed any more</span>', '<div class="s">Backups have stopped, and Google may have deleted the last one. Your progress is still on this phone.</div>' + buttons("Allow again"), "err"),
            controls("Last backup: Sunday, 07:02", off=True))
ticker = page("Backing up to your Google Drive, you@gmail.com. Only Location Ticker can open this backup.", controls("Last backup: 07:04"),
              storage("Location Ticker", "24.2 MB", [(BLUE, "Your history", "45.4 MB", 1), (AMBER, "Map and picture cache", "72.6 MB", 1), (MAGENTA, "Other app files", "77.6 MB", 1), (GREY, "Other apps and system", "354 GB", 74)], "195 MB", shared=("Your routes", "708 KB")),
              below=[DELETE])

CSS += '''.hi{background:#3A3A3C}.hi hr{border-color:#5A5A5C}.hi .line2{border-color:#747775}.err{background:#3A2322}.err .s{color:#E6C9C7}.err .line2{border-color:#8C6B69}.bad{color:#F2B8B5!important}.ci{display:flex;gap:10px;align-items:center}
.new{display:inline-block;margin-left:10px;background:#E3E3E3;color:#1B1B1B;border-radius:8px;font-size:11px;font-weight:700;padding:2px 7px;vertical-align:2px}.off{opacity:.4}
.step{display:flex;gap:12px;align-items:center;padding:7px 0;font-size:15px}.step.next{color:#C4C7C5}.spin{width:20px;height:20px;border-radius:50%;border:3px solid #5A5A5C;border-top-color:#E3E3E3;flex:none}.prog{height:6px;border-radius:3px;background:#5A5A5C;margin:10px 0 12px}.prog i{display:block;height:6px;border-radius:3px;background:#E3E3E3}
.dim{position:absolute;inset:0;background:#000A}.dlg{position:absolute;left:16px;right:16px;top:300px;background:#2B2C2E;border-radius:28px;padding:24px;text-align:center}.dlg .t{font-size:23px;margin:12px 0}.dlg p{text-align:left;margin:0 0 12px;font-size:15px;line-height:1.45;color:#C4C7C5}.ends{display:flex;justify-content:flex-end;gap:28px;font-weight:600;font-size:15px;padding-top:8px}'''

if __name__ == "__main__":
    mock.logo = b64(f"{COMMON}/common/src/main/assets/apps/icons/waypoint.png")
    mock.sheet("Backup in your own Google Drive", "Waypoint is the example; the page is shared by every app with a backup. All numbers are made up.", [
        ("1  Now", "Everyone shares the app's free 1 GB", before), ("2  After the update", "A card offers the move; backups go on as before", offer), ("3  Moving", "After Google's own question; copied, then checked", moving),
        ("4  Moved", "Real space left in your Google storage", after), ("5  Deleting the old backup", "Only when you choose to", confirm), ("6  New to the app", "Signed in, before the first backup", first),
        ("7  Google storage is full", "Says so; the last backup stays", full), ("8  Access removed at Google", "One tap to allow it again", gone), ("9  Location Ticker", "Shared routes stay online for friends", ticker)], "build/drive.html", CSS)
