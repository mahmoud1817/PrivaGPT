import { createServer } from 'node:http';
import { pathToFileURL } from 'node:url';
import { WebSocket, WebSocketServer } from 'ws';

export const limits = Object.freeze({
  joined: 6,
  sockets: 24,
  payloadBytes: 24 * 1024,
  bufferedBytes: 96 * 1024,
  joinMs: 12_000,
  aloneMs: 180_000,
  roomMs: 7_200_000,
  retiredMs: 7_200_000,
  maximumRememberedRooms: 4096,
  heartbeatMs: 20_000,
  messagesPerWindow: 96,
  messageWindowMs: 10_000,
});

const roomPattern = /^[0-9a-f]{32}$/;
const object = (value) => value !== null && typeof value === 'object' && !Array.isArray(value);
const has = (value, key) => Object.hasOwn(value, key);
const fits = (value, max) => typeof value === 'string' && value.length <= max;
const fieldSet = (value, keys) => Object.keys(value).every((key) => keys.includes(key));

/** Reconstruct only approved signaling fields. Do not relay arbitrary payloads or bytes. */
export function readSignal(signal) {
  if (!object(signal)) return null;
  if (has(signal, 'description') && fieldSet(signal, ['description'])) {
    const d = signal.description;
    if (!object(d) || !fieldSet(d, ['type', 'sdp']) ||
        (d.type !== 'offer' && d.type !== 'answer') || !fits(d.sdp, 20_000)) return null;
    const rows = d.sdp.split(/\r?\n/);
    const media = rows.filter((line) => line.startsWith('m='));
    if (rows[0] !== 'v=0' || media.length !== 1 || !media[0].startsWith('m=audio ')) return null;
    return { description: { type: d.type, sdp: d.sdp } };
  }
  if (has(signal, 'candidate') && fieldSet(signal, ['candidate'])) {
    const c = signal.candidate;
    if (!object(c) || !fieldSet(c, ['candidate', 'sdpMid', 'sdpMLineIndex', 'usernameFragment']) ||
        !fits(c.candidate, 2048) || (c.candidate !== '' && !c.candidate.startsWith('candidate:')) ||
        (c.sdpMid != null && !fits(c.sdpMid, 64)) ||
        (c.usernameFragment != null && !fits(c.usernameFragment, 256)) ||
        (c.sdpMLineIndex != null && (!Number.isInteger(c.sdpMLineIndex) || c.sdpMLineIndex < 0 || c.sdpMLineIndex > 32))) return null;
    return { candidate: {
      candidate: c.candidate,
      sdpMid: c.sdpMid ?? null,
      sdpMLineIndex: c.sdpMLineIndex ?? null,
      usernameFragment: c.usernameFragment ?? null,
    } };
  }
  return null;
}

export function makeSignalingServer(overrides = {}) {
  const config = { ...limits, ...overrides };
  const rooms = new Map();
  const retired = new Map();
  const state = new Map();

  const server = createServer({ requestTimeout: 10_000, headersTimeout: 8_000, maxHeaderSize: 8192, connectionsCheckingInterval: 1000 }, (request, response) => {
    const healthy = request.url === '/healthz' && (request.method === 'GET' || request.method === 'HEAD');
    response.writeHead(healthy ? 200 : 404, {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
    });
    response.end(request.method === 'HEAD' ? undefined : healthy ? '{"ok":true}' : '{"error":"not_found"}');
  });
  server.keepAliveTimeout = 5000;
  server.maxConnections = config.sockets + 32;

  const wss = new WebSocketServer({
    noServer: true,
    perMessageDeflate: false,
    maxPayload: config.payloadBytes,
    maxPendingAutoPongs: 4,
  });

  server.on('upgrade', (request, socket, head) => {
    if (request.url !== '/signal' || wss.clients.size >= config.sockets) {
      const status = request.url === '/signal' ? '503 Service Unavailable' : '404 Not Found';
      socket.end(`HTTP/1.1 ${status}\r\nConnection: close\r\nContent-Length: 0\r\n\r\n`);
      return;
    }
    wss.handleUpgrade(request, socket, head, (peer) => wss.emit('connection', peer));
  });

  function transmit(socket, data) {
    if (socket.readyState !== WebSocket.OPEN) return false;
    if (socket.bufferedAmount > config.bufferedBytes) {
      socket.terminate();
      return false;
    }
    socket.send(JSON.stringify(data), (error) => { if (error) socket.terminate(); });
    return true;
  }

  function fail(socket, code, fatal = false) {
    transmit(socket, { type: 'error', code });
    if (fatal && socket.readyState === WebSocket.OPEN) socket.close(1008, code);
  }

  function retire(key) {
    rooms.delete(key);
    retired.set(key, Date.now() + config.retiredMs);
  }

  function leave(socket) {
    const session = state.get(socket);
    if (!session || !session.room) return;
    const key = session.room;
    session.room = null;
    const room = rooms.get(key);
    if (!room) return;
    if (room.host === socket) room.host = null;
    if (room.guest === socket) room.guest = null;
    // End a completed pairing rather than let a new party silently take either role.
    retire(key);
    const remaining = room.host ?? room.guest;
    if (remaining) {
      const other = state.get(remaining);
      if (other?.room === key) {
        other.room = null;
      }
      transmit(remaining, { type: 'peer-left' });
      if (remaining.readyState === WebSocket.OPEN) remaining.close(1000, 'peer-left');
    }
  }

  function expire(room, code) {
    retire(room.key);
    for (const socket of [room.host, room.guest]) {
      if (!socket) continue;
      const session = state.get(socket);
      if (session?.room === room.key) {
        session.room = null;
      }
      fail(socket, code, true);
    }
  }

  wss.on('connection', (socket) => {
    const now = Date.now();
    const session = { room: null, opened: now, pingAt: now, isAlive: true, windowAt: now, messages: 0 };
    state.set(socket, session);
    socket.on('pong', () => { session.isAlive = true; });
    socket.on('error', () => { leave(socket); });
    socket.on('close', () => { leave(socket); state.delete(socket); });

    socket.on('message', (raw, binary) => {
      if (socket.readyState !== WebSocket.OPEN) return;
      const now = Date.now();
      if (now - session.windowAt >= config.messageWindowMs) {
        session.windowAt = now;
        session.messages = 0;
      }
      if (++session.messages > config.messagesPerWindow) {
        fail(socket, 'rate_limited', true);
        return;
      }
      if (!session.room && now - session.opened >= config.joinMs) {
        fail(socket, 'join_timeout', true);
        return;
      }
      let data;
      try {
        if (binary) throw new TypeError();
        data = JSON.parse(raw.toString('utf8'));
      } catch {
        fail(socket, 'invalid_message');
        return;
      }
      if (!object(data)) { fail(socket, 'invalid_message'); return; }

      if (data.type === 'join') {
        if (session.room) { fail(socket, 'already_joined'); return; }
        if (!fieldSet(data, ['type', 'room']) || typeof data.room !== 'string' || !roomPattern.test(data.room)) {
          fail(socket, 'invalid_room');
          return;
        }
        let room = rooms.get(data.room);
        const retiredUntil = retired.get(data.room);
        if (retiredUntil && now < retiredUntil) { fail(socket, 'room_expired', true); return; }
        if (retiredUntil) retired.delete(data.room);
        if (room && now >= room.deadline) {
          expire(room, 'room_expired');
          // Do not automatically join an invitation whose currently known room expired.
          fail(socket, 'room_expired', true);
          return;
        }
        if (room?.guest) { fail(socket, 'room_full', true); return; }
        // Each live room owns two slots from creation until closure or expiry.
        // A guest for an admitted room consumes the already-reserved slot.
        if (!room && (rooms.size * 2 + 2 > config.joined ||
            rooms.size + retired.size >= config.maximumRememberedRooms)) {
          fail(socket, 'capacity', true);
          return;
        }
        const role = room ? 'guest' : 'host';
        if (!room) {
          room = { key: data.room, host: socket, guest: null, deadline: now + config.aloneMs, createdAt: now };
          rooms.set(data.room, room);
        } else {
          room.guest = socket;
          room.deadline = room.createdAt + config.roomMs;
        }
        session.room = room.key;
        transmit(socket, { type: 'joined', role });
        if (room.guest && room.host) {
          transmit(room.host, { type: 'ready' });
          transmit(room.guest, { type: 'ready' });
        }
        return;
      }

      if (data.type !== 'signal' || !fieldSet(data, ['type', 'signal'])) {
        fail(socket, 'invalid_message');
        return;
      }
      if (!session.room) { fail(socket, 'join_required'); return; }
      const currentRoom = rooms.get(session.room);
      if (!currentRoom) { fail(socket, 'join_required'); return; }
      if (now >= currentRoom.deadline) { expire(currentRoom, 'room_expired'); return; }
      const other = currentRoom.host === socket ? currentRoom.guest : currentRoom.host;
      if (!other || other.readyState !== WebSocket.OPEN) { fail(socket, 'peer_not_ready'); return; }
      const clean = readSignal(data.signal);
      if (!clean) { fail(socket, 'invalid_message'); return; }
      transmit(other, { type: 'signal', signal: clean });
    });
  });

  const tick = setInterval(() => {
    const now = Date.now();
    for (const [key, expiresAt] of retired) {
      if (now >= expiresAt) retired.delete(key);
    }
    for (const room of rooms.values()) {
      if (now >= room.deadline) expire(room, 'room_expired');
    }
    for (const [socket, session] of state) {
      if (socket.readyState !== WebSocket.OPEN) continue;
      if (!session.room && now - session.opened >= config.joinMs) {
        fail(socket, 'join_timeout', true);
        continue;
      }
      if (now - session.pingAt < config.heartbeatMs) continue;
      if (!session.isAlive) {
        socket.terminate();
      } else {
        session.pingAt = now;
        session.isAlive = false;
        socket.ping(undefined, undefined, (err) => { if (err) socket.terminate(); });
      }
    }
  }, Math.min(1000, config.joinMs, config.aloneMs));
  tick.unref();

  function shutdown() {
    clearInterval(tick);
    for (const socket of wss.clients) socket.terminate();
    wss.close();
    return new Promise((resolve, reject) => server.close((error) => error && error.code !== 'ERR_SERVER_NOT_RUNNING' ? reject(error) : resolve()));
  }

  return { server, shutdown };
}

if (process.argv[1] && pathToFileURL(process.argv[1]).href === import.meta.url) {
  const { server, shutdown } = makeSignalingServer();
  const port = Number(process.env.PORT || 8787);
  const host = process.env.HOST || '127.0.0.1';
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('Invalid PORT');
  server.listen(port, host, () => console.log('PrivaGPT signaling server started.'));
  const stop = async () => {
    try { await shutdown(); } finally { process.exit(0); }
  };
  process.once('SIGTERM', stop);
  process.once('SIGINT', stop);
}
