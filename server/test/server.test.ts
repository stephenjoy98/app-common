/** Runs the Worker's answers against SQLite in memory, with sign-in tokens signed by a key made up here. */
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { test } from "node:test";
import { answer, MAX_LOOKS, tidy } from "../src/index.ts";
import { checkName } from "../src/names.ts";
import { whoIs } from "../src/token.ts";

const NOW = 1_800_000_000;
const PEPPER = "a pepper that is only for these tests, not the real one";
const PROJECTS = "medicrx=med-1, waypoint=way-2";
const RSA = { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]) };
const good = await crypto.subtle.generateKey(RSA, true, ["sign", "verify"]);
const other = await crypto.subtle.generateKey(RSA, true, ["sign", "verify"]);
const jwk = { ...(await crypto.subtle.exportKey("jwk", good.publicKey)), kid: "k1" };
const keys = async () => [jwk] as any;
const check: typeof whoIs = (t, p, s, n) => whoIs(t, p, s, n, keys);

const b64 = (x: string | ArrayBuffer) => Buffer.from(x as any).toString("base64url");
async function token(google: string, change: Record<string, unknown> = {}, head: Record<string, unknown> = {}, key = good.privateKey) {
  const body = { iss: "https://securetoken.google.com/med-1", aud: "med-1", sub: "u-" + google, iat: NOW - 10, auth_time: NOW - 10, exp: NOW + 3000,
    email: google + "@example.com", firebase: { identities: { "google.com": [google] } }, ...change };
  const text = `${b64(JSON.stringify({ alg: "RS256", kid: "k1", ...head }))}.${b64(JSON.stringify(body))}`;
  return `${text}.${b64(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(text)))}`;
}
const WAYPOINT = { aud: "way-2", iss: "https://securetoken.google.com/way-2" };

/** As much of D1 as the Worker uses. */
function world() {
  const db = new DatabaseSync(":memory:");
  db.exec(readFileSync(new URL("../schema.sql", import.meta.url), "utf8"));
  const prepare = (sql: string, args: any[] = []): any => {
    // node:sqlite takes ?1 by name only when they're all numbered.
    const values = () => (/\?\d/.test(sql) ? [Object.fromEntries(args.map((a, i) => [String(i + 1), a]).filter(([k]) => sql.includes("?" + k)))] : args);
    return {
      bind: (...a: any[]) => prepare(sql, a),
      run: async () => db.prepare(sql).run(...values()),
      all: async () => ({ results: db.prepare(sql).all(...values()) }),
      first: async (col?: string) => { const r = db.prepare(sql).get(...values()) as any; return r ? (col ? r[col] : r) : null; },
    };
  };
  const env: any = {
    DB: { prepare, batch: async (all: any[]) => { db.exec("BEGIN"); try { for (const s of all) await s.run(); db.exec("COMMIT"); } catch (e) { db.exec("ROLLBACK"); throw e; } } },
    LIMIT: { limit: async () => ({ success: true }) }, PROJECTS, PEPPER,
  };
  const ask = async (who: string | null, what: string, body?: unknown, now = NOW) => {
    const [method, path] = what.split(" ");
    const r = await answer(new Request("https://x" + path, { method, headers: who ? { authorization: "Bearer " + who } : {}, body: body === undefined ? undefined : JSON.stringify(body) }), env, now, check);
    return { status: r.status, ...((await r.json()) as any) };
  };
  return { db, env, ask };
}

test("which names are allowed", () => {
  for (const n of ["maplefox", "Maple_Fox9", "abc", "a".repeat(20)]) assert.ok("key" in checkName(n), n);
  for (const n of ["ab", "a".repeat(21), "maple fox", "maple-fox", "mаplefox", "<b>", "", null, 12345, "12345", "___", "Admin", "MedicRx", "claude"]) assert.ok("why" in checkName(n), String(n));
});

test("only good sign-ins are taken", async () => {
  const w = (t: string) => whoIs(t, PROJECTS, PEPPER, NOW, keys);
  assert.equal((await w(await token("g1")))?.app, "medicrx");
  const bad: [string, string][] = [
    ["another key", await token("g1", {}, {}, other.privateKey)],
    ["another project", await token("g1", { aud: "evil", iss: "https://securetoken.google.com/evil" })],
    ["issuer of another project", await token("g1", { iss: "https://securetoken.google.com/way-2" })],
    ["too old", await token("g1", { exp: NOW })],
    ["from the future", await token("g1", { iat: NOW + 600 })],
    ["no Google account", await token("g1", { firebase: { identities: {} } })],
    ["no signature", (await token("g1", {}, { alg: "none" })).replace(/[^.]*$/, "")],
    ["alg none", await token("g1", {}, { alg: "none" })],
    ["alg HS256", await token("g1", {}, { alg: "HS256" })],
    ["unknown key id", await token("g1", {}, { kid: "k2" })],
    ["nonsense", "a.b.c"], ["empty", ""],
  ];
  for (const [why, t] of bad) assert.equal(await w(t), null, why);
  const t = (await token("g1")).split(".");
  const changed = JSON.parse(Buffer.from(t[1], "base64url").toString()); changed.firebase.identities["google.com"] = ["g2"];
  assert.equal(await w([t[0], b64(JSON.stringify(changed)), t[2]].join(".")), null, "changed after signing");
  await assert.rejects(async () => whoIs(await token("g1"), PROJECTS, "", NOW, keys), /PEPPER/);
});

test("one name in every app", async () => {
  const { ask, db } = world(); const a = await token("g1"); const b = await token("g1", { ...WAYPOINT, sub: "another-uid" });
  assert.equal((await ask(a, "GET /v1/me")).name, null);
  assert.equal((await ask(a, "PUT /v1/me", { name: "MapleFox" })).name, "MapleFox");
  assert.equal((await ask(b, "GET /v1/me")).name, "MapleFox");
  assert.ok(!JSON.stringify(db.prepare("SELECT * FROM names").all()).match(/g1|example/), "the Google id and email aren't stored");
});

test("a name is one person's", async () => {
  const { ask } = world(); const a = await token("g1"); const b = await token("g2");
  await ask(a, "PUT /v1/me", { name: "maplefox" }); await ask(b, "PUT /v1/me", { name: "birch" });
  assert.deepEqual(await ask(b, "GET /v1/names/MAPLEFOX"), { status: 200, free: false, why: "taken" });
  assert.equal((await ask(b, "PUT /v1/me", { name: "MapleFox" })).status, 409);
  assert.equal((await ask(b, "GET /v1/me")).name, "birch", "and the old one is kept");
  assert.equal((await ask(a, "PUT /v1/me", { name: "MapleFox" })).name, "MapleFox", "other capitals are fine for its owner");
  for (const name of ["x", "admin", null, "a'; DROP TABLE names;--"]) assert.equal((await ask(b, "PUT /v1/me", { name })).status, 400);
});

test("a name given up waits 30 days", async () => {
  const { ask, env, db } = world(); const a = await token("g1"); const later = NOW + 31 * 86400;
  const fresh = { iat: later - 1, auth_time: later - 1, exp: later + 3000 };
  await ask(a, "PUT /v1/me", { name: "maplefox" }); await ask(a, "PUT /v1/me", { name: "birch" });
  assert.equal((await ask(await token("g2"), "PUT /v1/me", { name: "maplefox" })).status, 409);
  assert.equal((await ask(a, "PUT /v1/me", { name: "maplefox" })).name, "maplefox", "its owner can have it back");
  assert.equal((await ask(await token("g2", fresh), "PUT /v1/me", { name: "birch" }, later)).name, "birch");
  await ask(a, "DELETE /v1/me"); await tidy(env, NOW + 29 * 86400); assert.equal(db.prepare("SELECT COUNT(*) AS n FROM names").get()!.n, 2);
  await tidy(env, later); assert.equal(db.prepare("SELECT COUNT(*) AS n FROM names").get()!.n, 1);
});

test("nobody keeps many names", async () => {
  const { ask } = world(); const a = await token("g1");
  for (const name of ["one", "two", "three", "four"]) assert.equal((await ask(a, "PUT /v1/me", { name })).status, 200, name);
  assert.equal((await ask(a, "PUT /v1/me", { name: "five" })).status, 429);
  assert.equal((await ask(a, "GET /v1/me")).name, "four");
});

test("credit", async () => {
  const { ask, db } = world(); const a = await token("g1"); const b = await token("g2"); const item = "00062600388926";
  assert.equal((await ask(a, `PUT /v1/mine/${item}`)).status, 409, "not without a name");
  await ask(a, "PUT /v1/me", { name: "maplefox" }); await ask(b, "PUT /v1/me", { name: "birch" });
  await ask(a, `PUT /v1/mine/${item}`); await ask(a, `PUT /v1/mine/${item}`); await ask(b, `PUT /v1/mine/${item}`, undefined, NOW + 5);
  assert.deepEqual(await ask(b, `GET /v1/credits/medicrx/${item}`), { status: 200, names: ["maplefox", "birch"], many: 2 });
  assert.deepEqual((await ask(b, `GET /v1/credits/waypoint/${item}`)).names, []);
  assert.deepEqual((await ask(await token("g1", WAYPOINT), "GET /v1/mine")).items, [], "each app has its own");
  assert.deepEqual((await ask(a, "GET /v1/mine")).items, [item]);
  await ask(a, "PUT /v1/me", { name: "oak" });
  assert.deepEqual((await ask(b, `GET /v1/credits/medicrx/${item}`)).names, ["oak", "birch"], "a new name is on old things too");
  await ask(b, `DELETE /v1/mine/${item}`);
  assert.deepEqual((await ask(b, `GET /v1/credits/medicrx/${item}`)).names, ["oak"], "only one's own is taken off");
  await ask(a, "DELETE /v1/me");
  assert.equal(db.prepare("SELECT COUNT(*) AS n FROM credits").get()!.n, 0);
});

test("nobody can ask what a name is on", async () => {
  const { ask, env } = world(); const b = await token("g2");
  for (const what of ["GET /v1/credits/medicrx/1", "GET /v1/mine", "GET /v1/me", "PUT /v1/mine/1", "DELETE /v1/me", "GET /v1/names/maplefox"]) assert.equal((await ask(null, what)).status, 401, what);
  for (const what of ["GET /v1/mine/maplefox", "GET /v1/credits/medicrx", "GET /v1/credits/maplefox", "GET /v1/names", "GET /v1/mine/a/b", "PUT /v1/mine/a%2Fb", "PUT /v1/mine/%E0%A4%A", "POST /v1/me"])
    assert.equal((await ask(b, what)).status, 404, what);
  env.LIMIT.limit = async () => ({ success: false });
  assert.equal((await ask(b, "GET /v1/me")).status, 429);
});

test("names on so many items a day", async () => {
  const { ask, env, db } = world(); const a = await token("g1"); const b = await token("g2");
  for (let i = 0; i < MAX_LOOKS; i++) assert.equal((await ask(a, `GET /v1/credits/medicrx/${i}`)).status, 200);
  assert.deepEqual(await ask(a, "GET /v1/credits/medicrx/1"), { status: 429, error: "today" });
  assert.equal((await ask(await token("g1", WAYPOINT), "GET /v1/credits/medicrx/1")).status, 429, "nor through another app");
  assert.equal((await ask(a, "GET /v1/me")).status, 200, "the rest still works");
  assert.equal((await ask(b, "GET /v1/credits/medicrx/1")).status, 200, "others can");
  assert.deepEqual(Object.keys(db.prepare("SELECT * FROM looks").get()!), ["person", "day", "n"], "not what was looked at");
  const later = NOW + 86400;
  assert.equal((await ask(await token("g1", { iat: later - 1, auth_time: later - 1, exp: later + 3000 }), "GET /v1/credits/medicrx/1", undefined, later)).status, 200);
  await tidy(env, later); assert.equal(db.prepare("SELECT COUNT(*) AS n FROM looks").get()!.n, 1);
});
