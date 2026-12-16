// Realtime Database rules, against the emulator: every allowed path and the
// refusals that matter. Run with `npm test` (starts and stops the emulator).

import { readFileSync } from 'node:fs';
import { after, afterEach, before, describe, it } from 'mocha';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { get, ref, remove, serverTimestamp, set, update } from 'firebase/database';

const CODE = 'ABC234';
let env;

const db = (uid) => (uid ? env.authenticatedContext(uid) : env.unauthenticatedContext()).database();

function room(host, overrides = {}) {
  return {
    meta: {
      host, createdAt: serverTimestamp(), lastActive: serverTimestamp(),
      status: 'preparing', chunks: 2, bytes: 300000, v: 1,
    },
    spec: { json: '{"rows":6,"cols":8}', rows: 6, cols: 8, pieces: 48 },
    seats: { 0: host },
    members: { [host]: { name: 'Ann', seat: 0, joinedAt: serverTimestamp() } },
    ...overrides,
  };
}

/** Sets up a room as it is once open, with [others] seated after the host. */
async function openRoom(host = 'ann', others = []) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const r = room(host);
    r.meta.status = 'open';
    others.forEach((uid, i) => {
      r.seats[i + 1] = uid;
      r.members[uid] = { name: uid, seat: i + 1, joinedAt: Date.now() };
    });
    await set(ref(ctx.database(), `rooms/${CODE}`), r);
    await set(ref(ctx.database(), `images/${CODE}`), { 0: 'abc', 1: 'def' });
    await set(ref(ctx.database(), `ops/${CODE}/-Nop1`), { by: host, k: 'd', p: 1, x: 1, y: 2, o: 0, w: '', l: false });
    await set(ref(ctx.database(), `presence/${CODE}/${host}`), { name: 'Ann', seat: 0 });
  });
}

const op = (by, extra = {}) => ({ by, k: 'd', p: 3, x: 1.5, y: -2, o: 1, w: '2,4', l: false, ...extra });

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-puttogether',
    database: { rules: readFileSync(new URL('../database.rules.json', import.meta.url), 'utf8'), host: '127.0.0.1', port: 9000 },
  });
});
afterEach(() => env.clearDatabase());
after(() => env.cleanup());

describe('creating a room', () => {
  it('lets a signed-in player create a room as its host', async () => {
    await assertSucceeds(set(ref(db('ann'), `rooms/${CODE}`), room('ann')));
  });
  it('refuses signed-out players', async () => {
    await assertFails(set(ref(db(null), `rooms/${CODE}`), room('ann')));
  });
  it('refuses a code that is taken', async () => {
    await openRoom('ann');
    await assertFails(set(ref(db('bob'), `rooms/${CODE}`), room('bob')));
  });
  it('refuses naming someone else as host', async () => {
    await assertFails(set(ref(db('ann'), `rooms/${CODE}`), room('bob')));
  });
  it('refuses codes outside the alphabet', async () => {
    await assertFails(set(ref(db('ann'), 'rooms/ABCDE1'), room('ann')));
    await assertFails(set(ref(db('ann'), 'rooms/ABCDEFG'), room('ann')));
  });
  it('refuses too many pieces, or a count that does not match the grid', async () => {
    const big = room('ann', { spec: { json: '{}', rows: 25, cols: 25, pieces: 625 } });
    await assertFails(set(ref(db('ann'), `rooms/${CODE}`), big));
    const wrong = room('ann', { spec: { json: '{}', rows: 6, cols: 8, pieces: 47 } });
    await assertFails(set(ref(db('ann'), `rooms/${CODE}`), wrong));
  });
  it('refuses starting open, or with unknown fields', async () => {
    const r = room('ann');
    r.meta.status = 'open';
    await assertFails(set(ref(db('ann'), `rooms/${CODE}`), r));
    await assertFails(set(ref(db('ann'), `rooms/${CODE}`), room('ann', { extra: 1 })));
  });
});

describe('reading', () => {
  it('lets anyone signed in read a room by its code, to join', async () => {
    await openRoom('ann');
    await assertSucceeds(get(ref(db('zed'), `rooms/${CODE}`)));
  });
  it('never lets anyone list rooms', async () => {
    await openRoom('ann');
    await assertFails(get(ref(db('ann'), 'rooms')));
  });
  it('refuses signed-out readers', async () => {
    await openRoom('ann');
    await assertFails(get(ref(db(null), `rooms/${CODE}`)));
  });
  it('shows the picture, moves and presence to members only', async () => {
    await openRoom('ann', ['bob']);
    for (const path of ['images', 'ops', 'presence']) {
      await assertSucceeds(get(ref(db('bob'), `${path}/${CODE}`)));
      await assertFails(get(ref(db('zed'), `${path}/${CODE}`)));
    }
  });
});

describe('the picture', () => {
  it('lets the host upload chunks while preparing', async () => {
    await set(ref(db('ann'), `rooms/${CODE}`), room('ann'));
    await assertSucceeds(set(ref(db('ann'), `images/${CODE}/0`), 'chunk'));
  });
  it('refuses uploads from others, and after the room opens', async () => {
    await set(ref(db('ann'), `rooms/${CODE}`), room('ann'));
    await assertFails(set(ref(db('bob'), `images/${CODE}/0`), 'chunk'));
    await assertSucceeds(set(ref(db('ann'), `rooms/${CODE}/meta/status`), 'open'));
    await assertFails(set(ref(db('ann'), `images/${CODE}/1`), 'chunk'));
  });
  it('lets only the host open the room', async () => {
    await set(ref(db('ann'), `rooms/${CODE}`), room('ann'));
    await assertFails(set(ref(db('bob'), `rooms/${CODE}/meta/status`), 'open'));
  });
});

describe('joining', () => {
  const join = (uid, seat) => ({ [`seats/${seat}`]: uid, [`members/${uid}`]: { name: 'Bob', seat, joinedAt: serverTimestamp() } });

  it('lets a player take a free seat in an open room', async () => {
    await openRoom('ann');
    await assertSucceeds(update(ref(db('bob'), `rooms/${CODE}`), join('bob', 1)));
  });
  it('refuses joining while the host is still preparing', async () => {
    await set(ref(db('ann'), `rooms/${CODE}`), room('ann'));
    await assertFails(update(ref(db('bob'), `rooms/${CODE}`), join('bob', 1)));
  });
  it('refuses a taken seat, so a room never has more than 8', async () => {
    await openRoom('ann', ['bob']);
    await assertFails(update(ref(db('cat'), `rooms/${CODE}`), join('cat', 1)));
    await assertFails(update(ref(db('cat'), `rooms/${CODE}`), join('cat', 8)));
  });
  it('refuses membership without the matching seat', async () => {
    await openRoom('ann');
    await assertFails(set(ref(db('bob'), `rooms/${CODE}/members/bob`), { name: 'Bob', seat: 1 }));
    await assertFails(update(ref(db('bob'), `rooms/${CODE}`), { 'seats/1': 'bob', 'members/bob': { name: 'Bob', seat: 2 } }));
  });
  it('refuses seating someone else', async () => {
    await openRoom('ann');
    await assertFails(update(ref(db('bob'), `rooms/${CODE}`), join('cat', 1)));
  });
  it('lets a member rename themselves', async () => {
    await openRoom('ann', ['bob']);
    await assertSucceeds(set(ref(db('bob'), `rooms/${CODE}/members/bob/name`), 'Robert'));
  });
});

describe('moves', () => {
  it('lets members add moves as themselves', async () => {
    await openRoom('ann', ['bob']);
    await assertSucceeds(set(ref(db('bob'), `ops/${CODE}/-Nop2`), op('bob')));
    await assertSucceeds(set(ref(db('bob'), `ops/${CODE}/-Nop3`), { by: 'bob', k: 't', p: 5 }));
  });
  it('refuses moves from non-members, or signed as someone else', async () => {
    await openRoom('ann', ['bob']);
    await assertFails(set(ref(db('zed'), `ops/${CODE}/-Nop2`), op('zed')));
    await assertFails(set(ref(db('bob'), `ops/${CODE}/-Nop2`), op('ann')));
  });
  it('refuses pieces out of range and bad values', async () => {
    await openRoom('ann');
    await assertFails(set(ref(db('ann'), `ops/${CODE}/-Nop2`), op('ann', { p: 48 })));
    await assertFails(set(ref(db('ann'), `ops/${CODE}/-Nop2`), op('ann', { o: 4 })));
    await assertFails(set(ref(db('ann'), `ops/${CODE}/-Nop2`), op('ann', { x: 5000 })));
    await assertFails(set(ref(db('ann'), `ops/${CODE}/-Nop2`), { by: 'ann', k: 'd', p: 1 }));
    await assertFails(set(ref(db('ann'), `ops/${CODE}/-Nop2`), op('ann', { extra: true })));
  });
  it('never lets a move be changed or deleted while the room exists', async () => {
    await openRoom('ann');
    await assertFails(set(ref(db('ann'), `ops/${CODE}/-Nop1`), op('ann')));
    await assertFails(remove(ref(db('ann'), `ops/${CODE}/-Nop1`)));
    await assertFails(remove(ref(db('ann'), `ops/${CODE}`)));
  });
});

describe('presence', () => {
  it('lets members write and clear only their own presence', async () => {
    await openRoom('ann', ['bob']);
    await assertSucceeds(set(ref(db('bob'), `presence/${CODE}/bob`), { name: 'Bob', seat: 1, h: 4, x: 1, y: 2, o: 0, at: serverTimestamp() }));
    await assertSucceeds(update(ref(db('bob'), `presence/${CODE}/bob`), { x: null, y: null, o: null }));
    await assertFails(set(ref(db('bob'), `presence/${CODE}/ann`), { seat: 0 }));
    await assertSucceeds(remove(ref(db('bob'), `presence/${CODE}/bob`)));
  });
  it('refuses presence from non-members', async () => {
    await openRoom('ann');
    await assertFails(set(ref(db('zed'), `presence/${CODE}/zed`), { seat: 1 }));
  });
  it('lets members mark the room as active', async () => {
    await openRoom('ann', ['bob']);
    await assertSucceeds(set(ref(db('bob'), `rooms/${CODE}/meta/lastActive`), serverTimestamp()));
    await assertFails(set(ref(db('zed'), `rooms/${CODE}/meta/lastActive`), serverTimestamp()));
  });
});

describe('pausing', () => {
  it('lets any member pause the room as themselves, and continue it', async () => {
    await openRoom('ann', ['bob']);
    await assertSucceeds(set(ref(db('bob'), `rooms/${CODE}/pause`), { by: 'bob', at: serverTimestamp() }));
    await assertSucceeds(remove(ref(db('ann'), `rooms/${CODE}/pause`)));
  });
  it('refuses pausing as someone else, with unknown fields, or from outside the room', async () => {
    await openRoom('ann', ['bob']);
    await assertFails(set(ref(db('bob'), `rooms/${CODE}/pause`), { by: 'ann' }));
    await assertFails(set(ref(db('bob'), `rooms/${CODE}/pause`), { by: 'bob', why: 'tea' }));
    await assertFails(set(ref(db('zed'), `rooms/${CODE}/pause`), { by: 'zed' }));
  });
  it('refuses pausing a room that does not exist', async () => {
    await assertFails(set(ref(db('ann'), `rooms/${CODE}/pause`), { by: 'ann' }));
  });
  it('lets the last player delete a paused room', async () => {
    await openRoom('ann');
    await assertSucceeds(set(ref(db('ann'), `rooms/${CODE}/pause`), { by: 'ann', at: serverTimestamp() }));
    await assertSucceeds(remove(ref(db('ann'), `rooms/${CODE}`)));
  });
});

describe('leaving', () => {
  const everything = { [`rooms/${CODE}`]: null, [`images/${CODE}`]: null, [`ops/${CODE}`]: null, [`presence/${CODE}`]: null };

  it('lets a player give up their seat', async () => {
    await openRoom('ann', ['bob']);
    await assertSucceeds(update(ref(db('bob')), {
      [`rooms/${CODE}/seats/1`]: null, [`rooms/${CODE}/members/bob`]: null, [`presence/${CODE}/bob`]: null,
    }));
  });
  it("refuses taking someone else's seat away", async () => {
    await openRoom('ann', ['bob']);
    await assertFails(remove(ref(db('bob'), `rooms/${CODE}/seats/0`)));
    await assertFails(remove(ref(db('bob'), `rooms/${CODE}/members/ann`)));
  });
  it('lets the last player delete the room and everything in it', async () => {
    await openRoom('ann');
    await assertSucceeds(update(ref(db('ann')), everything));
  });
  it('refuses deleting a room others are still in', async () => {
    await openRoom('ann', ['bob']);
    await assertFails(update(ref(db('ann')), everything));
    await assertFails(remove(ref(db('ann'), `rooms/${CODE}`)));
  });
  it("refuses deleting a live room's picture", async () => {
    await openRoom('ann', ['bob']);
    await assertFails(remove(ref(db('bob'), `images/${CODE}`)));
  });
});
