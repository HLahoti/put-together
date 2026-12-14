#!/usr/bin/env node
// Deletes Together rooms nobody has used for a while, with their picture,
// moves and presence, plus any of those left behind by a room that is gone.
//
// Players' devices delete a room when the last player leaves, and members bump
// meta/lastActive every couple of minutes while they're in it. Rooms whose
// players never came back would otherwise stay forever: the project is on the
// Spark plan, which has no scheduled functions or TTL. Run this every so often
// (by hand, or from a local cron, which is free).
//
//   node cleanup.js --key ~/secrets/puttogether-service-account.json --url https://<db>.firebasedatabase.app            (dry run)
//   node cleanup.js --key ~/secrets/puttogether-service-account.json --url https://<db>.firebasedatabase.app --delete
//
// Uses the Admin SDK, which bypasses database.rules.json. Relies on the
// .indexOn for meta/lastActive in database.rules.json.

import { readFileSync } from 'node:fs';
import { parseArgs } from 'node:util';
import { pathToFileURL } from 'node:url';
import { applicationDefault, cert, initializeApp } from 'firebase-admin/app';
import { getDatabase } from 'firebase-admin/database';

const USAGE = `Usage: node cleanup.js --url <database-url> [--key <service-account.json>] [--delete] [options]

Without --delete this is a dry run: it lists what would go and deletes nothing.

Options:
  --url <url>           The Realtime Database URL (Firebase console → Realtime Database).
  --key <file>          Service-account key (or set GOOGLE_APPLICATION_CREDENTIALS).
  --delete              Actually delete.
  --idle-hours <n>      Delete rooms not used for this long (default 12).
  -h, --help            Show this help.`;

const TREES = ['images', 'ops', 'presence'];

/**
 * Finds, and unless [dryRun] deletes:
 *   1. rooms whose meta/lastActive is older than now − [idleHours] (or missing),
 *      with their images, ops and presence;
 *   2. images, ops and presence trees whose room no longer exists.
 * [listKeys](path) returns the child keys under a path without downloading
 * them (a shallow REST read), so a big picture is never fetched just to be deleted.
 */
export async function cleanup(db, listKeys, { now = Date.now(), idleHours = 12, dryRun = true, log = console.log } = {}) {
  const cutoff = now - idleHours * 3600 * 1000;
  const verb = dryRun ? 'would delete' : 'deleted';

  const stale = [];
  const snap = await db.ref('rooms').orderByChild('meta/lastActive').endAt(cutoff).get();
  snap.forEach((room) => {
    stale.push(room.key);
  });

  const live = new Set(await listKeys('rooms'));
  stale.forEach((code) => live.delete(code));
  const orphans = [];
  for (const tree of TREES) {
    for (const code of await listKeys(tree)) {
      if (!live.has(code) && !stale.includes(code)) orphans.push(`${tree}/${code}`);
    }
  }

  const update = {};
  for (const code of stale) {
    update[`rooms/${code}`] = null;
    for (const tree of TREES) update[`${tree}/${code}`] = null;
  }
  for (const path of orphans) update[path] = null;

  if (!dryRun && Object.keys(update).length > 0) await db.ref().update(update);
  log(`${verb} ${stale.length} idle room(s)${stale.length ? `: ${stale.join(', ')}` : ''}`);
  log(`${verb} ${orphans.length} leftover tree(s)${orphans.length ? `: ${orphans.join(', ')}` : ''}`);
  return { rooms: stale, orphans };
}

/** Shallow key listing over REST, against the emulator or a real database. */
export function restKeyLister(app, databaseUrl) {
  const emulator = process.env.FIREBASE_DATABASE_EMULATOR_HOST;
  return async (path) => {
    let url;
    let headers;
    if (emulator) {
      const ns = new URL(databaseUrl).searchParams.get('ns') ?? new URL(databaseUrl).hostname.split('.')[0];
      url = `http://${emulator}/${path}.json?ns=${ns}&shallow=true`;
      headers = { Authorization: 'Bearer owner' };
    } else {
      const token = await app.options.credential.getAccessToken();
      url = `${databaseUrl.replace(/\/$/, '')}/${path}.json?shallow=true`;
      headers = { Authorization: `Bearer ${token.access_token}` };
    }
    const res = await fetch(url, { headers });
    if (!res.ok) throw new Error(`Listing ${path} failed: ${res.status} ${await res.text()}`);
    const body = await res.json();
    return body ? Object.keys(body) : [];
  };
}

async function main() {
  const { values } = parseArgs({
    options: {
      url: { type: 'string' },
      key: { type: 'string' },
      delete: { type: 'boolean', default: false },
      'idle-hours': { type: 'string', default: '12' },
      help: { type: 'boolean', short: 'h', default: false },
    },
  });
  if (values.help || !values.url) {
    console.log(USAGE);
    process.exit(values.help ? 0 : 1);
  }
  const credential = values.key ? cert(JSON.parse(readFileSync(values.key, 'utf8'))) : applicationDefault();
  const app = initializeApp({ credential, databaseURL: values.url });
  const db = getDatabase(app);
  await cleanup(db, restKeyLister(app, values.url), {
    idleHours: Number(values['idle-hours']),
    dryRun: !values.delete,
  });
  process.exit(0);
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  main().catch((e) => {
    console.error(e.message ?? e);
    process.exit(1);
  });
}
