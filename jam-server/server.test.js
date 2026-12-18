'use strict';
const test = require('node:test');
const assert = require('node:assert');
const WebSocket = require('ws');
const { createServer, rooms } = require('./server');

// A fake phone: sends envelopes, and waits for the next message of a given type.
function phone(port) {
  const ws = new WebSocket(`ws://127.0.0.1:${port}/ws`);
  const inbox = [], waiters = [];
  ws.on('message', raw => {
    const m = JSON.parse(raw);
    const i = waiters.findIndex(w => w.type === m.type);
    if (i >= 0) waiters.splice(i, 1)[0].resolve(m.payload); else inbox.push(m);
  });
  return {
    ready: new Promise(r => ws.on('open', r)),
    send: (type, payload) => ws.send(JSON.stringify({ type, payload })),
    next: type => new Promise((resolve, reject) => {
      const i = inbox.findIndex(m => m.type === type);
      if (i >= 0) return resolve(inbox.splice(i, 1)[0].payload);
      waiters.push({ type, resolve });
      setTimeout(() => reject(new Error(`no ${type}`)), 2000);
    }),
    close: () => ws.close(),
  };
}

test('a full jam: create, join, play, chat, rate limit, handover', async () => {
  const server = createServer();
  await new Promise(r => server.listen(0, r));
  const { port } = server.address();
  const host = phone(port), guest = phone(port);
  await Promise.all([host.ready, guest.ready]);

  host.send('create_room', { name: 'Ethan', room_mode: 'collaborative' });
  const created = await host.next('room_created');
  assert.match(created.room_code, /^[A-Z2-9]{6}$/);
  assert.equal(created.is_host, true);

  const song = { id: 'abc', title: 'Ah Yeah', artist: 'Robert Glasper', duration_ms: 300000 };
  host.send('playback_action', { action: 'change_track', track: song, position_ms: 1000, is_playing: true });
  await host.next('sync_playback');

  guest.send('join_room', { room_code: created.room_code.toLowerCase(), name: 'Sam' });
  const sync = await guest.next('sync_state');
  assert.equal(sync.playback.current_track.title, 'Ah Yeah');
  assert.ok(sync.playback.position_ms >= 1000, 'guest lands where the song is now');
  assert.equal(sync.participants.length, 2);
  assert.equal((await host.next('user_joined')).name, 'Sam');

  guest.send('playback_action', { action: 'pause', position_ms: 5000 });
  const paused = await host.next('sync_playback');
  assert.equal(paused.is_playing, false);
  assert.equal(paused.from_user_id, sync.user_id, 'sender is stamped so it can ignore its own echo');

  host.send('send_chat', { text: '  hello  ' });
  assert.equal((await guest.next('chat_message')).text, 'hello');

  host.send('change_room_mode', { room_mode: 'host_only' });
  await guest.next('room_mode_changed');
  guest.send('playback_action', { action: 'play', position_ms: 0 });
  assert.equal((await guest.next('error')).code, 'forbidden');

  for (let i = 0; i < 13; i++) host.send('playback_action', { action: 'seek', position_ms: i });
  assert.equal((await host.next('error')).code, 'rate_limited');

  guest.send('join_room', { room_code: 'NOPE99', name: 'Sam' });
  assert.equal((await guest.next('error')).code, 'not_found');

  host.close();
  // A failed join leaves Sam in the room, so they inherit it when the host leaves.
  const handover = await guest.next('host_changed');
  assert.equal(handover.new_host_name, 'Sam');

  guest.close();
  await new Promise(r => setTimeout(r, 100));
  assert.equal(rooms.size, 0, 'empty rooms are deleted');
  await new Promise(r => server.close(r));
});

test('invite page', async () => {
  const server = createServer();
  await new Promise(r => server.listen(0, r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const page = await (await fetch(`${base}/?code=ab<c12`)).text();
  assert.match(page, /ABC12/);
  assert.doesNotMatch(page, /<c/);
  await new Promise(r => server.close(r));
});
