// Runs cleanup.js against the Realtime Database emulator: `npm test`.

import assert from 'node:assert/strict';
import { after, beforeEach, describe, it } from 'mocha';
import { initializeApp } from 'firebase-admin/app';
import { getDatabase } from 'firebase-admin/database';
import { cleanup, restKeyLister } from './cleanup.js';

// The emulator applies database.rules.json (and its index) to the project's default namespace.
const URL_ = 'http://127.0.0.1:9000?ns=demo-puttogether-default-rtdb';
const app = initializeApp({ projectId: 'demo-puttogether', databaseURL: URL_ });
const db = getDatabase(app);
const listKeys = restKeyLister(app, URL_);
const NOW = 1_800_000_000_000;
const HOUR = 3600 * 1000;
const quiet = () => {};

const room = (lastActive) => ({
  meta: { host: 'ann', createdAt: lastActive, lastActive, status: 'open', chunks: 1, bytes: 10, v: 1 },
  spec: { json: '{}', rows: 2, cols: 6, pieces: 12 },
  seats: { 0: 'ann' },
  members: { ann: { name: 'Ann', seat: 0 } },
});

async function seed() {
  await db.ref().set({
    rooms: { OLDAAA: room(NOW - 30 * HOUR), NEWBBB: room(NOW - HOUR) },
    images: { OLDAAA: { 0: 'x' }, NEWBBB: { 0: 'y' }, GONECC: { 0: 'z' } },
    ops: { OLDAAA: { a: { by: 'ann', k: 't', p: 1 } }, NEWBBB: { b: { by: 'ann', k: 't', p: 2 } }, GONECC: { c: { by: 'ann', k: 't', p: 3 } } },
    presence: { NEWBBB: { ann: { seat: 0 } }, GONECC: { ann: { seat: 0 } } },
  });
}

describe('cleanup', () => {
  beforeEach(seed);
  after(async () => {
    await db.ref().remove();
    await app.delete();
  });

  it('lists but deletes nothing on a dry run', async () => {
    const found = await cleanup(db, listKeys, { now: NOW, log: quiet });
    assert.deepEqual(found.rooms, ['OLDAAA']);
    assert.deepEqual(found.orphans.sort(), ['images/GONECC', 'ops/GONECC', 'presence/GONECC']);
    assert.ok((await db.ref('rooms/OLDAAA').get()).exists());
  });

  it('deletes idle rooms with everything in them, and leftovers of rooms that are gone', async () => {
    await cleanup(db, listKeys, { now: NOW, dryRun: false, log: quiet });
    for (const path of ['rooms/OLDAAA', 'images/OLDAAA', 'ops/OLDAAA', 'images/GONECC', 'ops/GONECC', 'presence/GONECC']) {
      assert.equal((await db.ref(path).get()).exists(), false, path);
    }
  });

  it('keeps rooms in use, with their picture, moves and presence', async () => {
    await cleanup(db, listKeys, { now: NOW, dryRun: false, log: quiet });
    for (const path of ['rooms/NEWBBB', 'images/NEWBBB', 'ops/NEWBBB', 'presence/NEWBBB']) {
      assert.ok((await db.ref(path).get()).exists(), path);
    }
  });

  it('honours --idle-hours', async () => {
    const found = await cleanup(db, listKeys, { now: NOW, idleHours: 48, log: quiet });
    assert.deepEqual(found.rooms, []);
  });
});
