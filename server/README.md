# PrivaGPT direct call signaling (proof of concept)

A single-instance Node.js 22+ signaling server for two-person audio calls. It relays only validated SDP and ICE candidates between two members of the same random, invitation-only room. Audio is handled by the peers' WebRTC connection; this server is **not** a TURN server, media relay, recorder, mailbox, or account service. No database and no message, invite, SDP, ICE, or raw media logging. Hosting-provider metadata logs may still exist, and the two participants may learn network metadata during ICE.

## Run and test

```sh
npm install --ignore-scripts
npm test
npm start
curl -fsS http://127.0.0.1:8787/healthz
```

The local endpoint is `ws://127.0.0.1:8787/signal` for server development. The Android UI requires a **trusted TLS endpoint**, `wss://YOUR-HOST/signal`. Put this process behind your hosting provider's HTTPS/WSS edge or a trusted reverse proxy, preserve WebSocket upgrades, and point health checks to `/healthz`. Bind via `HOST=0.0.0.0` and the platform's `PORT` when behind a hosted reverse proxy. Do not expose the plaintext process directly to the public internet.

### Optional Render deployment (not performed)

Use a repo containing this directory's contents, including the lockfile. You may copy the included `render.yaml` to that repo's root as a Blueprint; for a manually configured Web Service, set Build to `npm install --omit=dev --ignore-scripts`, Start to `npm start`, Health Check to `/healthz` and `HOST` to `0.0.0.0`. Use one instance. Give both callers the public service URL with `wss://` and `/signal`, not the HTTP health endpoint. [Render WebSockets](https://render.com/docs/websocket), [managed TLS](https://render.com/docs/tls), and [Free service limitations](https://render.com/docs/free) apply. Free hosting can cold-start, restart or suspend; it is not a production uptime guarantee. The template is not evidence of a live deployment.

## Wire protocol and limits

- WebSocket `/signal`: first message `{"type":"join","room":"<32 lowercase hex chars>"}`. Generate the 16 bytes with the client's cryptographically secure random generator and share the resulting code only with the intended peer. The first peer gets `{"type":"joined","role":"host"}`; the next gets role `guest`. Both then get `{"type":"ready"}`.
- Once ready, send `{"type":"signal","signal":{"description":{"type":"offer","sdp":"..."}}}` (or `answer`) or `{"type":"signal","signal":{"candidate":{"candidate":"candidate:...","sdpMid":"0","sdpMLineIndex":0,"usernameFragment":null}}}`. Only a single audio media section is accepted; video/data-channel SDP and non-signaling messages are not accepted.
- End by closing the socket; the remaining peer receives `{"type":"peer-left"}` and its signaling socket closes. Generate a fresh invite for a new call. Expired/closed room codes are rejected for two hours while the server process stays up.
- Limits: six joined peers globally, two per invite, 24 open sockets, 12 seconds to join, three minutes waiting for a guest, a maximum two-hour room, 24 KiB per message, 96 messages per 10 seconds per connection, and bounded room retirement and send buffers. Socket health is checked by WebSocket ping/pong. Errors are `{"type":"error","code":"..."}`; for example `room_full`, `capacity`, `peer_not_ready`, or `room_expired`.
- Rooms and recently retired invite codes live only in RAM. A restart discards them, and invitations are possession-based, not identity-bound. Never reuse or publish a room code. The server is a trusted signaling intermediary; this prototype does not authenticate peer identity or provide an independent cryptographic safety-number check.
- If direct connectivity fails (for example carrier NAT or a restricted Wi-Fi network), run a separate TURN service or add one with properly controlled credentials as a future feature. A free WebSocket worker does not solve NAT traversal. Local protocol tests verify signaling, not microphone permission, real phone audio, WebRTC network path, or hosted uptime.
