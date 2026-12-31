-- Usernames for every app by @stephenjoy98 (Cloudflare D1, SQLite). Run once: npm run db:init
-- "person" is a Google account's id scrambled with a secret only the Worker has. No email, real name or picture.

CREATE TABLE IF NOT EXISTS names (
  key    TEXT    PRIMARY KEY,         -- the name in small letters, as capitals make no difference
  name   TEXT    NOT NULL,            -- as the person writes it
  person TEXT    NOT NULL,
  freed  INTEGER                      -- unix seconds since it was given up; kept from others for 30 days, then erased
);
CREATE UNIQUE INDEX IF NOT EXISTS one_name_each ON names (person) WHERE freed IS NULL;

-- What somebody chose to have their name on. Nothing is here for what's shared anonymously.
CREATE TABLE IF NOT EXISTS credits (
  app    TEXT    NOT NULL,            -- "medicrx"
  item   TEXT    NOT NULL,            -- what it is in that app, such as a product's barcode
  person TEXT    NOT NULL,
  added  INTEGER NOT NULL,            -- unix seconds
  PRIMARY KEY (app, item, person)
);
CREATE INDEX IF NOT EXISTS credits_person ON credits (person, app);

-- Counted lookups of the names on an item, on 2026-12-30 and 31. Names can't be looked up any more.
DROP TABLE IF EXISTS looks;
