/**
 * One username for every app by @stephenjoy98: a Cloudflare Worker with a D1 database. README.md has the requests and the rules.
 *
 * What the apps promise, kept here:
 * - A person is a scrambled id. No email, real name or picture is stored, and nothing about requests is logged.
 * - Others see a name only on something it was put on. Nobody can ask what a name is on, except the person whose it is; and trying every
 *   item to find out is slow, as names are only shown to people who signed in, so many a day.
 * - Taking a name off, or deleting it, deletes the rows.
 */

import { checkName, HOLD_DAYS, isItem } from "./names.ts";
import { whoIs, type Who } from "./token.ts";

export interface Env {
  DB: D1Database;
  /** Requests a minute, by person. */
  LIMIT: RateLimit;
  /** "medicrx=firebase-project-id,…": whose sign-ins are taken. */
  PROJECTS: string;
  /** Google ids are scrambled with this. Changing it makes everybody lose their name. */
  PEPPER: string;
}

/** How many names one person may have given up in the last 30 days, so nobody keeps a lot of them from others. */
const MAX_HELD = 3;
const MAX_CREDITS = 5000;
/** How many items one person may see the names on in a day: plenty for using an app, too few for going through all there are. */
export const MAX_LOOKS = 300;
const DAY = 86400;

const json = (data: unknown, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    try {
      return await answer(request, env, Math.floor(Date.now() / 1000));
    } catch (e) {
      // What went wrong, never the request.
      console.error(e instanceof Error ? e.message : "failed");
      return json({ error: "server" }, 500);
    }
  },
  /** Once a day: names given up over 30 days ago are erased, and yesterday's counts of lookups. */
  async scheduled(_: ScheduledController, env: Env): Promise<void> {
    await tidy(env, Math.floor(Date.now() / 1000));
  },
};

export async function tidy(env: Env, now: number): Promise<void> {
  await env.DB.prepare("DELETE FROM names WHERE freed < ?").bind(now - HOLD_DAYS * DAY).run();
  await env.DB.prepare("DELETE FROM looks WHERE day < ?").bind(Math.floor(now / DAY)).run();
}

export async function answer(request: Request, env: Env, now: number, check = whoIs): Promise<Response> {
  const path = new URL(request.url).pathname.split("/").slice(1).map(decode);
  const ask = `${request.method} ${path.slice(0, 2).join("/")}`;
  if (ask === "GET ") return new Response("Usernames for the apps by @stephenjoy98. Source: https://github.com/stephenjoy98/app-common/tree/main/server\n");

  const token = /^Bearer (.+)$/.exec(request.headers.get("authorization") ?? "")?.[1];
  const who = token && token.length < 8192 ? await check(token, env.PROJECTS, env.PEPPER, now) : null;
  if (!who) return json({ error: "sign in" }, 401);
  if (!(await env.LIMIT.limit({ key: who.person })).success) return json({ error: "too many" }, 429);

  if (ask === "GET v1/credits" && path.length === 4) return await credited(env, who, path[2], path[3], now);
  if (ask === "GET v1/me" && path.length === 2) return json({ name: await nameOf(env, who) });
  if (ask === "PUT v1/me" && path.length === 2) return await take(request, env, who, now);
  if (ask === "DELETE v1/me" && path.length === 2) {
    await env.DB.batch([
      env.DB.prepare("DELETE FROM credits WHERE person = ?").bind(who.person),
      env.DB.prepare("UPDATE names SET freed = ? WHERE person = ? AND freed IS NULL").bind(now, who.person),
    ]);
    return json({ name: null });
  }
  if (ask === "GET v1/names" && path.length === 3) return await isFree(env, who, path[2], now);

  // Credits of one's own, only in the app the sign-in is from.
  if (ask === "GET v1/mine" && path.length === 2) {
    const r = await env.DB.prepare("SELECT item FROM credits WHERE person = ? AND app = ? ORDER BY added DESC").bind(who.person, who.app).all<{ item: string }>();
    return json({ items: r.results.map((x) => x.item) });
  }
  if (path[0] === "v1" && path[1] === "mine" && path.length === 3 && isItem(path[2])) {
    if (request.method === "PUT") return await credit(env, who, path[2], now);
    if (request.method === "DELETE") {
      await env.DB.prepare("DELETE FROM credits WHERE app = ? AND item = ? AND person = ?").bind(who.app, path[2], who.person).run();
      return json({ on: false });
    }
  }
  return json({ error: "not found" }, 404);
}

function decode(s: string): string {
  try {
    return decodeURIComponent(s);
  } catch {
    return "";
  }
}

async function nameOf(env: Env, who: Who): Promise<string | null> {
  return (await env.DB.prepare("SELECT name FROM names WHERE person = ? AND freed IS NULL").bind(who.person).first<string>("name")) ?? null;
}

/** Up to three names on [item], the first to put theirs on it first, and how many there are. */
async function credited(env: Env, who: Who, app: string, item: string, now: number): Promise<Response> {
  if (!/^[a-z-]{1,32}$/.test(app) || !isItem(item)) return json({ error: "not found" }, 404);
  // Only how many, never which. Not one more once it's enough, so asking on doesn't write on.
  const looked = await env.DB.prepare(
    "INSERT INTO looks (person, day, n) VALUES (?1, ?2, 1) ON CONFLICT (person, day) DO UPDATE SET n = n + 1 WHERE n < ?3 RETURNING n",
  ).bind(who.person, Math.floor(now / DAY), MAX_LOOKS).first<number>("n");
  if (looked === null) return json({ error: "today" }, 429);
  const r = await env.DB.prepare(
    "SELECT n.name, COUNT(*) OVER () AS many FROM credits c JOIN names n ON n.person = c.person AND n.freed IS NULL WHERE c.app = ? AND c.item = ? ORDER BY c.added LIMIT 3",
  ).bind(app, item).all<{ name: string; many: number }>();
  return json({ names: r.results.map((x) => x.name), many: r.results[0]?.many ?? 0 });
}

/** A name somebody else has, or gave up less than 30 days ago (?1 key, ?2 person, ?3 since when). */
const TAKEN = "SELECT 1 FROM names WHERE key = ?1 AND person <> ?2 AND (freed IS NULL OR freed > ?3)";

async function isFree(env: Env, who: Who, name: string, now: number): Promise<Response> {
  const ok = checkName(name);
  if ("why" in ok) return json({ free: false, why: ok.why });
  const taken = await env.DB.prepare(TAKEN).bind(ok.key, who.person, now - HOLD_DAYS * DAY).first();
  return json(taken ? { free: false, why: "taken" } : { free: true });
}

/** Gives [who] the name in the request. What theirs is on follows by itself, as credits are by person. */
async function take(request: Request, env: Env, who: Who, now: number): Promise<Response> {
  const text = await request.text();
  let name: unknown;
  try {
    name = text.length < 200 ? JSON.parse(text)?.name : null;
  } catch {
    name = null;
  }
  const ok = checkName(name);
  if ("why" in ok) return json({ error: ok.why }, 400);
  const since = now - HOLD_DAYS * DAY;
  const held = await env.DB.prepare("SELECT COUNT(*) AS n FROM names WHERE person = ? AND key <> ? AND freed > ?").bind(who.person, ok.key, since).first<number>("n");
  if ((held ?? 0) >= MAX_HELD) return json({ error: "changes" }, 429);
  // In one go, so two people asking at once can't both have it, and nobody loses their old name over one that's taken.
  await env.DB.batch([
    env.DB.prepare(`UPDATE names SET freed = ?4 WHERE person = ?2 AND freed IS NULL AND key <> ?1 AND NOT EXISTS (${TAKEN})`).bind(ok.key, who.person, since, now),
    env.DB.prepare(
      `INSERT INTO names (key, name, person, freed) SELECT ?1, ?4, ?2, NULL WHERE NOT EXISTS (${TAKEN})
       ON CONFLICT (key) DO UPDATE SET name = excluded.name, person = excluded.person, freed = NULL`,
    ).bind(ok.key, who.person, since, name),
  ]);
  const now_ = await nameOf(env, who);
  return now_ === name ? json({ name }) : json({ error: "taken" }, 409);
}

async function credit(env: Env, who: Who, item: string, now: number): Promise<Response> {
  if ((await nameOf(env, who)) === null) return json({ error: "no name" }, 409);
  const many = await env.DB.prepare("SELECT COUNT(*) AS n FROM credits WHERE person = ?").bind(who.person).first<number>("n");
  if ((many ?? 0) >= MAX_CREDITS) return json({ error: "too many" }, 429);
  await env.DB.prepare("INSERT OR IGNORE INTO credits (app, item, person, added) VALUES (?, ?, ?, ?)").bind(who.app, item, who.person, now).run();
  return json({ on: true });
}
