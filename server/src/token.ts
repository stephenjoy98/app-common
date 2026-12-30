/**
 * Checks a Firebase sign-in token, as Google describes for servers without its SDK:
 * https://firebase.google.com/docs/auth/admin/verify-id-tokens#verify_id_tokens_using_a_third-party_jwt_library
 * Each app has its own Firebase project, where the same person has another id. The Google account's id in the token is the same in
 * all of them, so that's what a person is known by here, scrambled.
 */

const KEYS = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
type Key = JsonWebKey & { kid: string };

let kept: { keys: Key[]; until: number } | null = null;

/** Google's current signing keys. They change every few hours; the answer says how long they're good for. */
async function googleKeys(now: number): Promise<Key[]> {
  if (kept && kept.until > now) return kept.keys;
  const r = await fetch(KEYS);
  if (!r.ok) throw new Error(`Google's keys: ${r.status}`);
  const age = Number(/max-age=(\d+)/.exec(r.headers.get("cache-control") ?? "")?.[1] ?? 600);
  kept = { keys: ((await r.json()) as { keys: Key[] }).keys, until: now + Math.min(age, 21600) };
  return kept.keys;
}

const bytes = (s: string) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0));
const part = (s: string) => JSON.parse(new TextDecoder().decode(bytes(s))) as Record<string, any>;

export interface Who {
  app: string;
  person: string;
}

/**
 * Who [token] belongs to and the app it's from, or null when it isn't a good one. [projects] is "medicrx=firebase-project-id,…";
 * [pepper] is the secret Google ids are scrambled with.
 */
export async function whoIs(token: string, projects: string, pepper: string, now: number, keys = googleKeys): Promise<Who | null> {
  let head, body, signature;
  const [h, b, s, more] = token.split(".");
  if (!h || !b || !s || more !== undefined) return null;
  try {
    head = part(h); body = part(b); signature = bytes(s);
  } catch {
    return null;
  }
  // Only this kind of signature: a token mustn't choose a weaker one itself.
  if (head.alg !== "RS256" || typeof head.kid !== "string") return null;
  const app = projects.split(",").map((p) => p.trim().split("=")).find(([, id]) => id && id === body.aud)?.[0];
  if (!app || body.iss !== `https://securetoken.google.com/${body.aud}`) return null;
  if (typeof body.sub !== "string" || !body.sub) return null;
  // A minute's room for clocks that differ.
  if (!(body.exp > now) || !(body.iat <= now + 60) || !(body.auth_time <= now + 60)) return null;
  const google = body.firebase?.identities?.["google.com"]?.[0];
  if (typeof google !== "string" || !google) return null;

  const jwk = (await keys(now)).find((k) => k.kid === head.kid);
  if (!jwk) return null;
  const rsa = { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" };
  const key = await crypto.subtle.importKey("jwk", { kty: jwk.kty, n: jwk.n, e: jwk.e }, rsa, false, ["verify"]);
  if (!(await crypto.subtle.verify(rsa, key, signature, new TextEncoder().encode(`${h}.${b}`)))) return null;
  return { app, person: await scramble(google, pepper) };
}

/** Can't be turned back, or tried out on known ids, without [pepper]. */
async function scramble(id: string, pepper: string): Promise<string> {
  if (pepper.length < 32) throw new Error("PEPPER is not set");
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(pepper), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const out = new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(id)));
  return [...out].map((x) => x.toString(16).padStart(2, "0")).join("");
}
