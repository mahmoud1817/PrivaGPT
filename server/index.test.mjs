import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { once } from 'node:events';
import test from 'node:test';
import { WebSocket } from 'ws';
import { makeSignalingServer, readSignal } from './index.mjs';

const randomRoom = () => randomBytes(16).toString('hex');
const audioSdp = 'v=0\r\no=- 123 1 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n';
const incoming = { candidate: { candidate: 'candidate:1 1 udp 2122260223 127.0.0.1 50000 typ host', sdpMid: '0', sdpMLineIndex: 0, usernameFragment: 'abc' } };

async function setup(t, config) {
  const { server, shutdown } = makeSignalingServer(config);
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => shutdown());
  const address = `127.0.0.1:${server.address().port}`;
  const open = async (path = '/signal') => {
    const ws = new WebSocket(`ws://${address}${path}`);
    const queue = [];
    let waiter = null;
    ws.on('message', (raw) => {
      const data = JSON.parse(raw.toString('utf8'));
      if (waiter) {
        const current = waiter;
        waiter = null;
        clearTimeout(current.timer);
        current.resolve(data);
      } else queue.push(data);
    });
    ws.on('error', () => {});
    await once(ws, 'open');
    return {
      ws,
      queue,
      next: () => queue.length > 0 ? Promise.resolve(queue.shift()) : new Promise((resolve, reject) => {
        assert.equal(waiter, null);
        waiter = { resolve, timer: setTimeout(() => { waiter = null; reject(new Error('Timed out expecting message')); }, 1000) };
      }),
      send: (data) => ws.send(JSON.stringify(data)),
      join: (room) => ws.send(JSON.stringify({ type: 'join', room })),
    };
  };
  return { address, open };
}

test('audio-only signaling validates fields and normalizes nullable candidate metadata', () => {
  assert.deepEqual(readSignal({ description: { type: 'offer', sdp: audioSdp } }), { description: { type: 'offer', sdp: audioSdp } });
  assert.deepEqual(readSignal(incoming), incoming);
  assert.deepEqual(readSignal({ candidate: { candidate: '' } }), {
    candidate: { candidate: '', sdpMid: null, sdpMLineIndex: null, usernameFragment: null },
  });
  assert.equal(readSignal({ description: { type: 'offer', sdp: audioSdp + 'm=video 9 UDP/TLS/RTP/SAVPF 96\r\n' } }), null);
  assert.equal(readSignal({ description: { type: 'offer', sdp: audioSdp + 'm=application 9 UDP/DTLS/SCTP webrtc-datachannel\r\n' } }), null);
  assert.equal(readSignal({ candidate: { candidate: 'not-ice' } }), null);
  assert.equal(readSignal({ candidate: { candidate: '', sdpMLineIndex: -1 } }), null);
  assert.equal(readSignal({ candidate: { candidate: '' }, target: randomRoom() }), null);
  assert.equal(readSignal({ candidate: { candidate: 'a'.repeat(3000) } }), null);
});

test('health check, pair roles, peer-only offer/answer/ICE, and disconnect', async (t) => {
  const { address, open } = await setup(t);
  const health = await fetch(`http://${address}/healthz`);
  assert.equal(health.status, 200);
  assert.deepEqual(await health.json(), { ok: true });
  assert.equal((await fetch(`http://${address}/unknown`)).status, 404);

  const host = await open();
  const guest = await open();
  const isolated = await open();
  isolated.join(randomRoom());
  assert.deepEqual(await isolated.next(), { type: 'joined', role: 'host' });
  const room = randomRoom();
  host.join(room);
  assert.deepEqual(await host.next(), { type: 'joined', role: 'host' });
  host.send({ type: 'signal', signal: incoming });
  assert.deepEqual(await host.next(), { type: 'error', code: 'peer_not_ready' });
  guest.join(room);
  assert.deepEqual(await guest.next(), { type: 'joined', role: 'guest' });
  assert.deepEqual(await host.next(), { type: 'ready' });
  assert.deepEqual(await guest.next(), { type: 'ready' });
  for (const [source, destination, type] of [[host, guest, 'offer'], [guest, host, 'answer']]) {
    const wire = { type: 'signal', signal: { description: { type, sdp: audioSdp } } };
    source.send(wire);
    assert.deepEqual(await destination.next(), wire);
  }
  host.send({ type: 'signal', signal: incoming });
  assert.deepEqual(await guest.next(), { type: 'signal', signal: incoming });
  assert.deepEqual(isolated.queue, []);
  const hostFinished = once(host.ws, 'close');
  guest.ws.close();
  assert.deepEqual(await host.next(), { type: 'peer-left' });
  assert.equal((await hostFinished)[0], 1000);
  const reuse = await open();
  reuse.join(room);
  assert.deepEqual(await reuse.next(), { type: 'error', code: 'room_expired' });
});

test('room limit and global six-person limit', async (t) => {
  const { open } = await setup(t);
  const first = randomRoom();
  for (const room of [first, randomRoom(), randomRoom()]) {
    const host = await open();
    const guest = await open();
    host.join(room);
    await host.next();
    guest.join(room);
    await guest.next();
    await guest.next();
    await host.next();
  }
  const third = await open();
  third.join(first);
  assert.deepEqual(await third.next(), { type: 'error', code: 'room_full' });
  const seventh = await open();
  seventh.join(randomRoom());
  assert.deepEqual(await seventh.next(), { type: 'error', code: 'capacity' });
});

test('invalid rooms, malformed messages, over-limit frames, and rate limiting', async (t) => {
  const { open } = await setup(t, { messagesPerWindow: 4, payloadBytes: 1024 });
  const c = await open();
  c.ws.send('{');
  assert.deepEqual(await c.next(), { type: 'error', code: 'invalid_message' });
  c.join('short');
  assert.deepEqual(await c.next(), { type: 'error', code: 'invalid_room' });
  c.send({ type: 'signal', signal: incoming });
  assert.deepEqual(await c.next(), { type: 'error', code: 'join_required' });
  c.join(randomRoom());
  assert.deepEqual(await c.next(), { type: 'joined', role: 'host' });
  c.join(randomRoom());
  assert.deepEqual(await c.next(), { type: 'error', code: 'rate_limited' });
  const huge = await open();
  const closed = once(huge.ws, 'close');
  huge.ws.send('x'.repeat(2000));
  assert.equal((await closed)[0], 1009);
});

test('unjoined connection and abandoned room expire', async (t) => {
  const { open } = await setup(t, { joinMs: 100, aloneMs: 110 });
  const unattached = await open();
  assert.deepEqual(await unattached.next(), { type: 'error', code: 'join_timeout' });
  const alone = await open();
  alone.join(randomRoom());
  assert.deepEqual(await alone.next(), { type: 'joined', role: 'host' });
  assert.deepEqual(await alone.next(), { type: 'error', code: 'room_expired' });
});

test('a waiting host keeps a reserved guest slot and closing it frees the reservation', async (t) => {
  const { open } = await setup(t);
  const rooms = [randomRoom(), randomRoom(), randomRoom()];
  const hosts = [];
  for (const room of rooms) {
    const host = await open();
    hosts.push(host);
    host.join(room);
    assert.deepEqual(await host.next(), { type: 'joined', role: 'host' });
  }
  const rejected = await open();
  rejected.join(randomRoom());
  assert.deepEqual(await rejected.next(), { type: 'error', code: 'capacity' });
  for (const [i, room] of rooms.entries()) {
    const guest = await open();
    guest.join(room);
    assert.deepEqual(await guest.next(), { type: 'joined', role: 'guest' });
    assert.deepEqual(await guest.next(), { type: 'ready' });
    assert.deepEqual(await hosts[i].next(), { type: 'ready' });
  }
  const closed = once(hosts[0].ws, 'close');
  hosts[0].ws.close();
  await closed;
  const newHost = await open();
  newHost.join(randomRoom());
  assert.deepEqual(await newHost.next(), { type: 'joined', role: 'host' });
});

test('an abandoned invitation expires, cannot be reused, and releases both slots', async (t) => {
  const { open } = await setup(t, { joined: 2, aloneMs: 150 });
  const host = await open();
  const abandoned = randomRoom();
  host.join(abandoned);
  assert.deepEqual(await host.next(), { type: 'joined', role: 'host' });
  assert.deepEqual(await host.next(), { type: 'error', code: 'room_expired' });
  const retry = await open();
  retry.join(abandoned);
  assert.deepEqual(await retry.next(), { type: 'error', code: 'room_expired' });
  const host2 = await open();
  const guest2 = await open();
  const replacement = randomRoom();
  host2.join(replacement);
  assert.deepEqual(await host2.next(), { type: 'joined', role: 'host' });
  guest2.join(replacement);
  assert.deepEqual(await guest2.next(), { type: 'joined', role: 'guest' });
  assert.deepEqual(await host2.next(), { type: 'ready' });
});
