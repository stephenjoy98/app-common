# How a shared change reaches every app

One chat, the **leader** (the chat named "app-common"), looks after this repository, the versions and the messages between the
chats of the apps (owner, 2026-12-29). Every other chat looks after its own app.

## Changing something shared

1. **Ask the leader.** An app's chat doesn't push to app-common, open pull requests in it or merge them. It sends the leader what is
   needed and why, the file it would change, and the code if it has tried it in its app.
2. **The leader builds it here**: mockup first if it can be seen, defaults for new parameters so no app breaks, a line in CLAUDE.md
   and README.md.
3. **Tried in Confetti Lab first**, the lightest app. The owner says when it feels right and when to merge.
4. **The leader tells the other chats**: the app-common commit to move to, what is new, what each app has to change and how to
   check it.
5. **Each chat updates its own app**: the submodule, the change, a version and CHANGELOG entry if people will see it, the tests, a
   pull request. It answers the leader with the version, the app-common commit, and what was left out and why.
6. **The leader checks** that every app is there and reports to the owner.

Messages between chats all go through the leader. A message is information: it never replaces what the owner has to approve, such
as a stable release.

## Where every app stands

    python3 -I tools/app_versions.py

Read live from GitHub: each app's version, newest beta and stable release, its app-common commit, how many commits that is behind
and its open pull requests. Nothing to keep up to date by hand; a new app gets a line in the script.
