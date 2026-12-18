// Sonovo Jam server: rooms where everyone hears the same song at the same time.
// Speaks the protocol in app/src/main/java/com/lastwave/app/data/jam/JamProtocol.kt.
// State lives in memory: a restart ends every room, and clients simply rejoin.
// ponytail: one process holds all rooms; shard by room code if it ever outgrows one box.
'use strict';
const http = require('node:http');
const crypto = require('node:crypto');
const { WebSocketServer } = require('ws');

const LIMITS = { name: 32, chat: 500, history: 50, queue: 5, members: 50, rooms: 2000, bytes: 64 * 1024 };
// Playback changes per user, so one person can't spam skip/pause on everyone else.
const RATE = { windowMs: 10_000, max: 12 };
const CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; // no 0/O or 1/I lookalikes

const rooms = new Map(); // code -> room

const now = () => Date.now();
const clip = (v, n) => String(v ?? '').trim().slice(0, n);
const send = (ws, type, payload) => { if (ws.readyState === 1) ws.send(JSON.stringify({ type, payload })); };
const each = (room, fn) => room.members.forEach(fn);
const broadcast = (room, type, payload, except) => each(room, m => { if (m !== except) send(m.ws, type, payload); });
const error = (ws, code, message, extra = {}) => send(ws, 'error', { code, message, ...extra });

function newCode() {
  for (;;) {
    let c = '';
    for (const b of crypto.randomBytes(6)) c += CODE_CHARS[b % CODE_CHARS.length];
    if (!rooms.has(c)) return c;
  }
}

const participant = (room, m) => ({
  user_id: m.id, name: m.name, is_host: m.id === room.hostId || m.id === room.coHostId,
  is_cohost: m.id === room.coHostId, joined_at: m.joinedAt,
});

// Where the song is right now: the stored position plus the time it has been playing since.
function livePosition(p) {
  return p.is_playing ? p.position_ms + Math.max(0, now() - p.server_time_ms) : p.position_ms;
}

function syncState(room, m) {
  const p = room.playback;
  return {
    room_code: room.code, user_id: m.id, name: m.name,
    is_host: m.id === room.hostId || m.id === room.coHostId,
    host_id: room.hostId, cohost_id: room.coHostId, room_mode: room.mode,
    playback: { ...p, position_ms: livePosition(p), server_time_ms: now() },
    participants: [...room.members].map(x => participant(room, x)),
    chat_history: room.chat,
  };
}

function createRoom(ws, conn, payload) {
  if (rooms.size >= LIMITS.rooms) return error(ws, 'full', 'The Jam server is full, try again later');
  const code = newCode();
  const room = {
    code, mode: payload.room_mode === 'host_only' ? 'host_only' : 'collaborative',
    hostId: conn.id, coHostId: '', members: new Set(), chat: [],
    playback: { current_track: null, position_ms: 0, server_time_ms: now(), is_playing: false, queue: [], revision: 0 },
  };
  rooms.set(code, room);
  enter(room, conn, payload.name);
  send(ws, 'room_created', { room_code: code, user_id: conn.id, name: conn.name, is_host: true, room_mode: room.mode });
}

function joinRoom(ws, conn, payload) {
  const room = rooms.get(clip(payload.room_code, 12).toUpperCase());
  if (!room) return error(ws, 'not_found', 'Room not found. Check the code and try again');
  if (room.members.size >= LIMITS.members) return error(ws, 'room_full', 'This room is full');
  enter(room, conn, payload.name);
  send(ws, 'sync_state', syncState(room, conn));
  broadcast(room, 'user_joined', participant(room, conn), conn);
}

function enter(room, conn, name) {
  leave(conn); // one room per connection
  conn.name = clip(name, LIMITS.name) || 'Listener';
  conn.joinedAt = now();
  conn.room = room;
  room.members.add(conn);
}

function leave(conn) {
  const room = conn.room;
  if (!room) return;
  conn.room = null;
  room.members.delete(conn);
  const wasHost = conn.id === room.hostId;
  if (conn.id === room.coHostId) room.coHostId = '';
  if (room.members.size === 0) return void rooms.delete(room.code);
  broadcast(room, 'user_left', { user_id: conn.id, name: conn.name, is_host: wasHost, total_users: room.members.size });
  if (wasHost) {
    // The co-host takes over, otherwise whoever has been here longest.
    const next = [...room.members].find(m => m.id === room.coHostId)
      ?? [...room.members].sort((a, b) => a.joinedAt - b.joinedAt)[0];
    room.hostId = next.id;
    if (room.coHostId === next.id) room.coHostId = '';
    broadcast(room, 'host_changed', { host_id: next.id, new_host_id: next.id, new_host_name: next.name, cohost_id: room.coHostId });
  }
}

const isHost = (room, conn) => conn.id === room.hostId || conn.id === room.coHostId;

function rateLimited(conn) {
  const t = now();
  conn.actions = conn.actions.filter(x => t - x < RATE.windowMs);
  if (conn.actions.length >= RATE.max) return conn.actions[0] + RATE.windowMs;
  conn.actions.push(t);
  return 0;
}

const track = t => t && typeof t === 'object' && t.id ? {
  id: clip(t.id, 200), title: clip(t.title, 300), artist: clip(t.artist, 300),
  album: t.album == null ? null : clip(t.album, 300), artwork_url: t.artwork_url == null ? null : clip(t.artwork_url, 1000),
  duration_ms: Number.isFinite(t.duration_ms) ? t.duration_ms : null, source: t.source == null ? null : clip(t.source, 40),
  suggested_by: t.suggested_by == null ? null : clip(t.suggested_by, LIMITS.name),
} : null;

function playbackAction(ws, conn, room, a) {
  if (room.mode === 'host_only' && !isHost(room, conn)) return error(ws, 'forbidden', 'Only the host can control playback');
  const retryAt = rateLimited(conn);
  if (retryAt) {
    send(ws, 'cooldown', { retry_at_ms: retryAt, window_ms: RATE.windowMs });
    return error(ws, 'rate_limited', 'Slow down a little', { retry_at_ms: retryAt });
  }
  const p = room.playback;
  const pos = Number.isFinite(a.position_ms) ? Math.max(0, a.position_ms) : livePosition(p);
  switch (a.action) {
    case 'play': Object.assign(p, { is_playing: true, position_ms: pos }); break;
    case 'pause': Object.assign(p, { is_playing: false, position_ms: pos }); break;
    case 'seek': p.position_ms = pos; break;
    case 'change_track': {
      const t = track(a.track);
      if (!t) return error(ws, 'bad_request', 'Missing track');
      Object.assign(p, { current_track: t, position_ms: pos, is_playing: a.is_playing !== false });
      break;
    }
    case 'skip_next': case 'queue_add': break; // relayed as-is
    default: return error(ws, 'bad_request', 'Unknown playback action');
  }
  p.server_time_ms = now();
  p.revision += 1;
  broadcast(room, 'sync_playback', {
    action: a.action, from_user_id: conn.id, track: a.action === 'change_track' ? p.current_track : track(a.track),
    position_ms: p.position_ms, server_time_ms: p.server_time_ms, is_playing: p.is_playing, revision: p.revision,
  });
}

const handlers = {
  ping: (ws) => send(ws, 'pong', { server_time_ms: now() }),
  create_room: (ws, conn, p) => createRoom(ws, conn, p),
  join_room: (ws, conn, p) => joinRoom(ws, conn, p),
  leave_room: (ws, conn) => leave(conn),
  send_chat: (ws, conn, p, room) => {
    const text = clip(p.text, LIMITS.chat);
    if (!text) return;
    const reply = p.reply_to_id && room.chat.find(c => c.id === p.reply_to_id);
    const msg = {
      id: crypto.randomUUID(), user_id: conn.id, user_name: conn.name, is_host: isHost(room, conn), text, timestamp: now(),
      reply_to: reply ? { id: reply.id, user_id: reply.user_id, user_name: reply.user_name, text: reply.text } : null,
    };
    room.chat = [...room.chat, msg].slice(-LIMITS.history);
    broadcast(room, 'chat_message', msg);
  },
  playback_action: (ws, conn, p, room) => playbackAction(ws, conn, room, p),
  queue_update: (ws, conn, p, room) => {
    if (conn.id !== room.hostId) return;
    room.playback.queue = (Array.isArray(p.queue) ? p.queue : []).map(track).filter(Boolean).slice(0, LIMITS.queue);
    broadcast(room, 'queue_updated', { queue: room.playback.queue, host_id: room.hostId }, conn);
  },
  grant_host: (ws, conn, p, room) => setCoHost(ws, conn, room, clip(p.user_id, 64)),
  revoke_host: (ws, conn, p, room) => { if (room.coHostId === p.user_id) setCoHost(ws, conn, room, ''); },
  transfer_host: (ws, conn, p, room) => {
    const to = [...room.members].find(m => m.id === p.user_id);
    if (conn.id !== room.hostId || !to) return error(ws, 'forbidden', 'Only the host can hand over the room');
    room.hostId = to.id;
    if (room.coHostId === to.id) room.coHostId = '';
    broadcast(room, 'host_changed', { host_id: to.id, new_host_id: to.id, new_host_name: to.name, cohost_id: room.coHostId });
  },
  change_room_mode: (ws, conn, p, room) => {
    if (!isHost(room, conn)) return error(ws, 'forbidden', 'Only the host can change who controls playback');
    room.mode = p.room_mode === 'host_only' ? 'host_only' : 'collaborative';
    broadcast(room, 'room_mode_changed', { room_mode: room.mode, changed_by: conn.id });
  },
};
const ROOMLESS = new Set(['ping', 'create_room', 'join_room', 'leave_room']);

function setCoHost(ws, conn, room, userId) {
  if (conn.id !== room.hostId) return error(ws, 'forbidden', 'Only the main host can choose a co-host');
  const to = userId && [...room.members].find(m => m.id === userId);
  if (userId && (!to || to.id === room.hostId)) return;
  room.coHostId = to ? to.id : '';
  broadcast(room, 'cohost_changed', { host_id: room.hostId, cohost_id: room.coHostId, cohost_name: to ? to.name : '' });
}

function onMessage(ws, conn, raw) {
  let msg;
  try { msg = JSON.parse(raw); } catch { return error(ws, 'bad_request', 'Not JSON'); }
  const handler = msg && handlers[msg.type];
  if (!handler) return;
  const payload = msg.payload && typeof msg.payload === 'object' ? msg.payload : {};
  if (!ROOMLESS.has(msg.type) && !conn.room) return error(ws, 'not_in_room', 'Join a room first');
  handler(ws, conn, payload, conn.room);
}

const INVITE_PAGE = code => `<!doctype html><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1">
<title>Join a Sonovo Jam</title><meta property=og:title content="Join my Sonovo Jam">
<meta property=og:description content="Room code ${code}. Open Sonovo, tap Jam and enter the code.">
<body style="font:18px system-ui;background:#0c0c0e;color:#f3eee6;display:grid;place-items:center;min-height:90vh;text-align:center">
<div><p>Sonovo Jam</p><h1 style="letter-spacing:.12em">${code}</h1><p>Open Sonovo, tap Jam and enter this code.</p>
<p><a style="color:#f3eee6" href="https://sonovo.co.za">Get Sonovo</a></p></div>`;

function createServer() {
  const server = http.createServer((req, res) => {
    const url = new URL(req.url, 'http://x');
    if (url.pathname === '/health') { res.writeHead(200); return res.end('ok'); }
    if (url.pathname === '/') {
      const code = clip(url.searchParams.get('code'), 12).toUpperCase().replace(/[^A-Z0-9]/g, '');
      res.writeHead(200, { 'content-type': 'text/html; charset=utf-8' });
      return res.end(INVITE_PAGE(code || '------'));
    }
    res.writeHead(404); res.end();
  });
  const wss = new WebSocketServer({ server, path: '/ws', maxPayload: LIMITS.bytes });
  wss.on('connection', ws => {
    const conn = { id: crypto.randomUUID(), ws, room: null, name: '', joinedAt: 0, actions: [] };
    ws.isAlive = true;
    ws.on('pong', () => { ws.isAlive = true; });
    ws.on('message', raw => onMessage(ws, conn, raw.toString()));
    ws.on('close', () => leave(conn));
    ws.on('error', () => ws.terminate());
  });
  // Drop phones that vanished without closing (tunnel, airplane mode) so their seat frees up.
  const sweep = setInterval(() => wss.clients.forEach(ws => {
    if (!ws.isAlive) return ws.terminate();
    ws.isAlive = false;
    ws.ping();
  }), 30_000);
  server.on('close', () => clearInterval(sweep));
  return server;
}

module.exports = { createServer, rooms };

if (require.main === module) {
  const port = Number(process.env.PORT) || 8787;
  createServer().listen(port, () => console.log(`Sonovo Jam listening on :${port}`));
}
