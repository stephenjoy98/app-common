/** Which usernames are allowed. The app checks the same before it asks, so keep both in step. */

export const HOLD_DAYS = 30;

/** Names that would pass for the apps themselves, or for somebody who speaks for them. */
const RESERVED = new Set([
  "admin", "administrator", "anonymous", "app", "apps", "developer", "everyone", "help", "me", "moderator", "nobody", "null",
  "official", "owner", "root", "security", "someone", "staff", "support", "system", "undefined", "unknown", "user", "username", "you",
  "anthropic", "claude", "firebase", "github", "google", "healthcanada", "health_canada",
  "confetti_lab", "confettilab", "cookbook", "cookbook_recipes", "heatmap", "location_ticker", "locationticker", "medicrx", "medic_rx",
  "mycopi", "pulse", "toolkit", "waypoint",
]);

/** The name's key (capitals make no difference), or why it can't be used. */
export function checkName(name: unknown): { key: string } | { why: string } {
  if (typeof name !== "string" || !/^[A-Za-z0-9_]{3,20}$/.test(name)) return { why: "form" };
  if (!/[A-Za-z]/.test(name)) return { why: "letters" };
  const key = name.toLowerCase();
  return RESERVED.has(key) ? { why: "reserved" } : { key };
}

/** What a credit is for: an app's own id, never free text. */
export const isItem = (item: string) => /^[A-Za-z0-9_.-]{1,64}$/.test(item);
