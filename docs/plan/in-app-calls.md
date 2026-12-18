# In-app voice calls: graduation demo

## Scope
- Two Android users open **Assistant → In-app voice call (experimental)** and use the
  same trusted WSS endpoint and a new private one-time invitation. The host generates
  the code and shares it separately; the guest joins with that code. This does not
  dial a phone number, ring a background phone, or attach to WhatsApp/Telegram.
- A single signaling process admits six **joined** participants,
  two per room, and at most 24 open sockets (including pending handshakes). This is
  up to three simultaneous one-to-one calls, not a six-person group call.
- The foreground-only Activity uses an isolated bundled WebView, Android mic approval,
  WebRTC audio, mute and hang-up. When the Activity goes to the background, it stops
  media and closes the peer/session. No background mic, recording or live call
  transcription/translation in this POC. The translation keyboard is independent.
- Audio uses the WebRTC path between participants; encrypted relay is possible if a
  separate TURN service is configured. The signaling server forwards validated
  connection metadata only, stores active and retired rooms transiently in memory,
  and does not account for identity beyond possession of the invite. Trust the
  configured signaling service and share the code privately. No production privacy,
  persistence or uptime guarantee.

## Signaling service
See [server README](../../server/README.md). One Node.js 22+ instance, no database.
Run npm ci --ignore-scripts and npm test in the server folder. For phones, publish
the server behind a trusted TLS proxy and supply wss://YOUR-HOST/signal. The app
does not contain a preconfigured host, credentials, or published Internet service
in this revision. Render's Free Web Service supports WSS; cold starts, restarts
and quotas apply. The free tier hosts signaling, not a TURN relay. If direct audio
fails across networks, choose the optional STUN helper and separately configure a
trusted TURN provider as needed. Do not hardcode TURN secrets in source.

## Verification
- Backend tests: authenticated-by-invite pairing, six-user admission, room isolation,
  malformed payload and rate guards, expiry and hang-up.
- Host-browser acoustic-free smoke test: use Playwright and Chromium with a fake
  microphone, local WSS and two browser contexts; require RTP audio bytes in both
  directions, mute state, peer hang-up, and released audio tracks. From the project
  root, run CHROMIUM=/path/to/chromium node server/voice-client.e2e.mjs with
  Playwright installed. The self-signed certificate exception is local-test-only.
- Physical Android acceptance still requires two devices on the same trusted WSS
  instance; check permission denial/grant, echo, actual sound, lock/home termination,
  different networks and TURN. A browser smoke test is not Android verification.

### Verification record (Preview 1.0.4)
Five signaling tests passed. The optional browser test passed in two isolated
headless Chromium instances using synthetic microphones and local WSS: both
peers received RTP audio bytes, mute toggled the track, hang-up notified the peer,
and the microphone track stopped. Android microphone/WebView and real-network
ICE including mobile carrier NAT were not device-tested. No server was deployed.

## متابعة التقرير الكامل (11 ديسمبر 2026)
- خادم الإشارات يحجز مكان الضيف لحظة قبول الغرفة. ثلاث غرف ثنائية في نموذج التخرج؛ أي غرفة مقبولة تستطيع استقبال الطرف الآخر ضمن الحجز.
- انتظار الضيف ٣ دقائق، ثم تظهر رسالة مناسبة وتُستبدل الدعوة. الواجهة لا تطلب المايك قبل إشعار الجاهزية من الخادم، وتميّز الدعوة المنتهية والغرفة الممتلئة وازدحام الخدمة.
- الخروج من الشاشة أو إنهاء المكالمة يحرر الصوت والاتصال. حالة الغرف في ذاكرة الخادم لا تنتقل عبر إعادة تشغيله؛ بعد انقطاعه استخدم دعوة جديدة. الدعوة لا تتحقق من هوية من يحمل الرمز.
- فحوص محلية: ٧ اختبارات Node و٣ تشغيلات Chromium مع ميكروفونين اصطناعيين؛ استقبال الصوت في الجهتين، الكتم، الإنهاء، المايك مغلق أثناء الانتظار والدعوة المنتهية. لا نشر أو هاتفان حقيقيان ضمن هذا التحقق.
