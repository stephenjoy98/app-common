# Usernames for every app

A small [Cloudflare Worker](https://developers.cloudflare.com/workers/) with a D1 database. A person makes one username, and every app
they sign in to with the same Google account has it. In an app they can choose to put it on something they share.

Each app has its own Firebase project, where the same person has a different id. So names need one place of their own, and that's here.
Live at `https://app-usernames.stephenjoy98.workers.dev`.

## What it keeps

- **The username**, with the Google account's id scrambled (HMAC-SHA-256 with a secret only the Worker has). Never the email address, the
  real name or the picture: they're in the sign-in token, but aren't read or stored.
- **What somebody chose to put their name on**: the app and the item (in MedicRx a product's barcode), with the scrambled id. Things
  shared anonymously never come here.
- **How many items somebody looked up today**, never which ones, for the limit below. Deleted the day after.
- Requests aren't logged.

Others only see names on an item they ask about. Nobody can ask what a name is on, except the person whose it is. Somebody could still try
item after item to piece that together, so names are only shown to people who signed in, on at most 300 items a day each. That makes it
slow, not impossible: a barcode somebody has in mind can always be looked up. Whoever runs the
service could look it up in the database, so an app must say, before a name is put on something, what that gives away.

## Requests

Every one needs `Authorization: Bearer <Firebase ID token>` from one of the apps. Answers are JSON.

| Request | Answer |
|---|---|
| `GET /v1/credits/{app}/{item}` | `{names, many}`: up to three names on it, the first to share it first, and how many there are. 429 `today` after 300 in a day |
| `GET /v1/me` | `{name}`, or `null` |
| `GET /v1/names/{name}` | `{free}`, and `why` not: `form`, `letters`, `reserved`, `taken` |
| `PUT /v1/me` with `{"name": "maplefox"}` | `{name}`. 400 not allowed, 409 `taken`, 429 `changes` |
| `DELETE /v1/me` | Deletes every credit and gives up the name |
| `GET /v1/mine` | `{items}`: what one's name is on, in this app |
| `PUT /v1/mine/{item}`, `DELETE /v1/mine/{item}` | Puts one's name on it, or takes it off. 409 `no name` |

401 is a missing or bad sign-in, 429 `too many` more than 60 requests a minute.

## Rules

- 3 to 20 letters, digits or `_`, with a letter in it. Capitals make no difference. Some are kept, see `src/names.ts`.
- A name that's changed or deleted is kept from others for 30 days, so nobody can pass for its last owner, who can take it back. Then
  it's erased (a daily job). One can't change again after three in 30 days.
- A changed name changes on everything it's on.

- Later, perhaps: top contributors (the owner, 2026-12-30). Only how many things a name is on, never which, and only for people who chose to be
  on that list.

## Setup

```sh
npm install
npx wrangler d1 create app-usernames       # put the id in wrangler.toml
npm run db:init
npm run deploy
npx wrangler secret put PROJECTS           # medicrx=<Firebase project id>,waypoint=<…>,…
openssl rand -hex 32 | tr -d '\n' | npx wrangler secret put PEPPER
```

**Never set `PEPPER` again**: everybody would lose their name. It can't be read back, and nothing else needs it.

To add an app, set `PROJECTS` again with all the apps in it. The app's id there (`a-z` and `-`) is what's in `/v1/credits/{app}`.

To take away a name that's abusive: `npx wrangler d1 execute app-usernames --remote --command "UPDATE names SET freed = unixepoch() WHERE key = 'the_name'"`.

After a change to `schema.sql`, run `npm run db:init` before `npm run deploy`: it only adds what's missing.

## Working on it

`npm run check` checks the types; `npm test` runs the answers against SQLite with made-up sign-ins, never the live service. Apps out
there keep asking the way they were built to: add fields, but don't change or remove any. A new way goes under `/v2`.
