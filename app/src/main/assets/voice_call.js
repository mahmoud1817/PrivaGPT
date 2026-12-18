'use strict';
const strings = {
  ar: {
    "sasHeading": "رمز التحقق لهذه المكالمة",
    "sasHelp": "قارنوا الأرقام الستة عبر وسيلة موثوقة منفصلة عن المكالمة، لا عبر صوت المكالمة نفسها. إذا اختلف الرمزان، فأنهوا المكالمة. لا يكفي تطابق الرمز لإثبات الهوية.",
    "sasUnavailable": "تعذّر إنشاء رمز تحقق لهذا الاتصال. لا تعتمد هذه المكالمة على أنها موثّقة.",
    "title": "مكالمة PrivaGPT",
    "heading": "مكالمة داخل PrivaGPT",
    "description": "مكالمة صوتية بين طرفين برمز خاص. يجب أن يستخدم الطرف الآخر الإصدار نفسه وخادم الربط نفسه.",
    "endpointLabel": "رابط خادم الربط",
    "roomLabel": "رمز الدعوة",
    "generate": "أنشئ رمزًا",
    "copy": "انسخ الرمز",
    "sharing": "أرسل الرمز ورابط الخادم إلى الشخص المقصود فقط. يمرّر خادم الربط بيانات إنشاء الاتصال ولا يسجّل الصوت.",
    "network": "خيارات الشبكة",
    "stun": "اسمح بـ STUN من Google للمساعدة في الاتصال بين شبكتين",
    "iceHelp": "STUN يكتشف عنوان الشبكة وقد لا يكفي. TURN اختياري يمرّر الصوت المشفّر عند تعذّر المسار المباشر.",
    "turnLabel": "خادم TURN اختياري",
    "turnUser": "اسم مستخدم TURN",
    "turnPass": "كلمة مرور TURN",
    "idle": "أدخل رابط الخادم والرمز، ثم اضغط على «ابدأ».",
    "start": "ابدأ / انضم",
    "end": "إنهاء",
    "resume": "شغّل صوت الطرف الآخر",
    "experimental": "تستمر المكالمات التجريبية ما دامت هذه الشاشة مفتوحة. لا يدعم هذا الإصدار تسجيل المكالمات أو إجراءها عبر شريحة الاتصال أو ترجمتها صوتيًا.",
    "roomLength": "٣٢ خانة",
    "unmute": "ألغِ كتم الميكروفون",
    "mute": "اكتم الميكروفون",
    "expired": "انتهت صلاحية الدعوة. اطلب من المضيف إنشاء رمز جديد.",
    "full": "في الغرفة طرفان بالفعل. اطلب رمزًا جديدًا.",
    "capacity": "الخدمة مشغولة. جرّب بعد انتهاء إحدى المكالمات.",
    "joinTimeout": "انتهت مهلة الانضمام. حاول مجددًا.",
    "rateLimit": "طلبات كثيرة في وقت قصير. انتظر قليلًا وحاول مجددًا.",
    "invalidCode": "رمز الدعوة غير صالح.",
    "invalidInput": "أدخل رابط wss ينتهي بـ /signal ورمز دعوة صحيح.",
    "unsupported": "لا يستطيع WebView على هذا الجهاز بدء اتصال صوتي آمن.",
    "invalidTurn": "راجع عنوان TURN واسم المستخدم وكلمة المرور.",
    "connecting": "جارٍ الاتصال بخادم الربط. الميكروفون متوقف.",
    "serverTimeout": "تعذّر الانضمام لخادم الربط في الوقت المحدد.",
    "serverClosed": "انقطع الاتصال بخادم الربط أو أغلق الخادم الاتصال.",
    "serverError": "تعذّر الاتصال بخادم الربط. راجع الرابط والشهادة.",
    "peerError": "تعذّر إنشاء اتصال الصوت.",
    "socketError": "تعذّر فتح اتصال بخادم الربط.",
    "connected": "المكالمة متصلة.",
    "reconnecting": "انقطع الصوت مؤقتًا؛ جارٍ انتظار عودة اتصال الشبكة…",
    "disconnected": "الاتصال انقطع. جرّب من جديد.",
    "iceFailed": "فشل الاتصال الصوتي. جرّب شبكة أخرى أو خادم TURN.",
    "micDenied": "امنح إذن الميكروفون من إعدادات التطبيق ثم حاول مجددًا.",
    "micError": "تعذّر تجهيز الميكروفون أو بدء الاتصال.",
    "waiting": "في انتظار انضمام الطرف الآخر بالرمز نفسه. الميكروفون متوقف.",
    "waitingTimeout": "انتهت مهلة الانتظار. أنشئ دعوة جديدة أو اطلب رمزًا جديدًا.",
    "joinRejected": "خادم الربط رفض الطلب. جرّب من جديد.",
    "peerEnded": "أنهى الطرف الآخر المكالمة. أنشئ دعوة جديدة للمكالمة التالية.",
    "preparing": "انضمّ الطرفان؛ جارٍ تجهيز الميكروفون وإنشاء الاتصال الصوتي…",
    "audioTimeout": "انتهت مهلة توصيل الصوت. جرّب بدعوة جديدة.",
    "generated": "تم إنشاء رمز. شاركه قبل الانضمام.",
    "copyNeedsCode": "أنشئ رمزًا أو اكتب رمز الدعوة أولًا.",
    "copied": "نُسخ الرمز.",
    "copySelection": "حُدّد الرمز؛ انسخه من قائمة تحديد النص.",
    "ended": "أنهيت المكالمة. أنشئ دعوة جديدة للمكالمة التالية.",
    "playError": "تعذّر تشغيل الصوت على الجهاز.",
    "screenClosed": "انتهت المكالمة لأن شاشة الاتصال أُغلقت."
  },
  en: {
    "sasHeading": "Verification code for this call",
    "sasHelp": "Compare all six digits over a separate trusted channel, not by reading them aloud on this call. Hang up if the codes differ. Matching codes alone do not prove identity.",
    "sasUnavailable": "A verification code is unavailable for this connection. Do not treat the call as verified.",
    "title": "PrivaGPT call",
    "heading": "PrivaGPT voice call",
    "description": "A one-to-one voice call with a private code. Both people need the same app version and signaling server.",
    "endpointLabel": "Signaling server address",
    "roomLabel": "Invite code",
    "generate": "Create code",
    "copy": "Copy code",
    "sharing": "Share the code and server address only with the person you’re calling. The signaling server relays connection setup; it does not record audio.",
    "network": "Network options",
    "stun": "Use Google STUN to help connect across networks",
    "iceHelp": "STUN discovers your network address, but may not be enough. Optional TURN relays encrypted audio if a direct connection fails.",
    "turnLabel": "Optional TURN server",
    "turnUser": "TURN username",
    "turnPass": "TURN password",
    "idle": "Enter the server address and code, then tap Start.",
    "start": "Start / Join",
    "end": "End",
    "resume": "Play the other person’s audio",
    "experimental": "Experimental calls run only while this screen is open. This version does not record calls, place cellular calls, or translate audio.",
    "roomLength": "32 characters",
    "unmute": "Unmute microphone",
    "mute": "Mute microphone",
    "expired": "The invite expired. Ask the host to create a new code.",
    "full": "This room already has two people. Ask for a new code.",
    "capacity": "The service is busy. Try again after a call ends.",
    "joinTimeout": "Joining timed out. Try again.",
    "rateLimit": "Too many requests. Wait a moment and try again.",
    "invalidCode": "The invite code is invalid.",
    "invalidInput": "Enter a wss address ending in /signal and a valid invite code.",
    "unsupported": "This device’s WebView cannot start a secure audio connection.",
    "invalidTurn": "Check the TURN address, username, and password.",
    "connecting": "Connecting to the signaling server. The microphone is off.",
    "serverTimeout": "The signaling server did not respond in time.",
    "serverClosed": "The signaling server disconnected or closed the connection.",
    "serverError": "Could not reach the signaling server. Check the address and certificate.",
    "peerError": "Could not set up the audio connection.",
    "socketError": "Could not open a connection to the signaling server.",
    "connected": "Call connected.",
    "reconnecting": "Audio dropped temporarily. Waiting for the network…",
    "disconnected": "The connection dropped. Try again.",
    "iceFailed": "The audio connection failed. Try a different network or a TURN server.",
    "micDenied": "Allow the microphone in app settings and try again.",
    "micError": "Could not prepare the microphone or connection.",
    "waiting": "Waiting for the other person to join with this code. The microphone is off.",
    "waitingTimeout": "Waiting timed out. Create a new invite or ask for a new code.",
    "joinRejected": "The signaling server rejected the request. Try again.",
    "peerEnded": "The other person ended the call. Create a new invite for the next call.",
    "preparing": "Both people are here. Setting up the microphone and connecting audio…",
    "audioTimeout": "The audio connection timed out. Try a new invite.",
    "generated": "Code created. Share it before joining.",
    "copyNeedsCode": "Create a code or enter the invite code first.",
    "copied": "Code copied.",
    "copySelection": "The code is selected. Copy it from the text selection menu.",
    "ended": "You ended the call. Create a new invite for the next call.",
    "playError": "Could not play audio on this device.",
    "screenClosed": "The call ended because the call screen closed."
  }
};
const language = document.documentElement.lang === 'ar' ? 'ar' : 'en';
const tr = key => strings[language][key];

for (const el of document.querySelectorAll('[data-text]')) el.textContent = tr(el.dataset.text);
for (const el of document.querySelectorAll('[data-placeholder]')) el.placeholder = tr(el.dataset.placeholder);
const $ = id => document.getElementById(id);
const e = Object.fromEntries(['endpoint','room','generate','copy','stun','turn','turn-user','turn-pass','status','start','mute','end','resume-audio','remote','sas','sas-code','sas-help','sas-unavailable'].map(x=>[x,$(x)]));
let session = null;
const status = msg => { e.status.textContent = msg; };
function setControls() {
  const busy = session !== null;
  for (const id of ['endpoint','generate','stun','turn','turn-user','turn-pass','start']) e[id].disabled = busy;
  e.room.readOnly = busy;
  e.end.disabled = !busy;
  e.mute.disabled = !session?.stream;
  e.mute.textContent = session?.muted ? tr('unmute') : tr('mute');
  e.mute.setAttribute('aria-pressed', String(Boolean(session?.muted)));
}
// Audio-only calls support one media section. A session-level fingerprint, a media-level
// fingerprint or equal copies at both levels are valid. Any ambiguity fails verification.
function dtlsAudioFingerprint(sdp) {
  if (typeof sdp !== 'string' || !sdp || sdp.length > 65_000) return null;
  const media = [];
  const fingerprints = new Set();
  for (const line of sdp.split(/\r\n|\n/)) {
    if (line.startsWith('m=')) media.push(line);
    if (!/^\s*a=fingerprint/i.test(line)) continue;
    const match = /^a=fingerprint:sha-256 ((?:[\da-f]{2}:){31}[\da-f]{2})$/i.exec(line);
    if (!match) return null;
    fingerprints.add(match[1].replaceAll(':','').toLowerCase());
  }
  if (media.length !== 1 || !/^m=audio [1-9]\d* UDP\/TLS\/RTP\/SAVPF(?: \d+)+$/.test(media[0]) ||
      fingerprints.size !== 1) return null;
  return fingerprints.values().next().value;
}

async function deriveSafetyCode(localSdp, remoteSdp) {
  const local = dtlsAudioFingerprint(localSdp);
  const remote = dtlsAudioFingerprint(remoteSdp);
  if (!local || !remote || local === remote) return null;
  const canonical = 'PrivaGPT-call-sas-v1\n' + [local, remote].sort().join('\n');
  const hash = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(canonical)));
  // Six leading hash bytes remain exactly representable; modulo bias is less than 1 in 2^28.
  let value = 0;
  for (const byte of hash.subarray(0,6)) value = value * 256 + byte;
  return String(value % 1_000_000).padStart(6,'0');
}

let safetyEpoch = 0;
function clearSafetyCode() {
  ++safetyEpoch;
  e.sas.hidden = true;
  e['sas-code'].textContent = '';
  e['sas-code'].hidden = true;
  e['sas-help'].hidden = true;
  e['sas-unavailable'].hidden = true;
}
async function showSafetyCode(s, peer) {
  clearSafetyCode();
  const generation = safetyEpoch;
  // Use stable descriptions; pending renegotiations are not bound to the active audio.
  const localSdp = peer.currentLocalDescription?.sdp;
  const remoteSdp = peer.currentRemoteDescription?.sdp;
  let code;
  try { code = await deriveSafetyCode(localSdp, remoteSdp); } catch { code = null; }
  if (generation !== safetyEpoch || s !== session || peer !== s.peer ||
      document.hidden || peer.connectionState !== 'connected' ||
      dtlsAudioFingerprint(localSdp) !== dtlsAudioFingerprint(peer.currentLocalDescription?.sdp) ||
      dtlsAudioFingerprint(remoteSdp) !== dtlsAudioFingerprint(peer.currentRemoteDescription?.sdp)) return;
  if (code) {
    // A text-only live region exposes the code. The explanation is visible, not sent externally.
    e['sas-code'].hidden = false;
    e['sas-help'].hidden = false;
    e.sas.hidden = false;
    e['sas-code'].textContent = code;
  } else {
    e['sas-unavailable'].hidden = false;
    e.sas.hidden = false;
  }
}

function finish(message) {
  const old = session; session = null;
  clearSafetyCode();
  if (old) {
    clearTimeout(old.timer);
    old.stream?.getTracks().forEach(t=>t.stop());
    if (old.peer) old.peer.close();
    if (old.socket && old.socket.readyState < WebSocket.CLOSING) old.socket.close();
  }
  e.remote.pause();
  e.remote.srcObject = null;
  e['resume-audio'].hidden = true;
  setControls();
  if (message) status(message);
}
function signal(s, signal) {
  if (s === session && s.socket?.readyState === WebSocket.OPEN) s.socket.send(JSON.stringify({type:'signal',signal}));
}
function endpoint() {
  try {
    const u = new URL(e.endpoint.value.trim());
    if (u.protocol !== 'wss:' || u.username || u.password || u.hash || u.search || u.pathname !== '/signal') return null;
    return u.href;
  } catch { return null; }
}
function rtcOptions() {
  const iceServers=[];
  if (e.stun.checked) iceServers.push({urls:'stun:stun.l.google.com:19302'});
  const turn=e.turn.value.trim();
  if (turn) {
    if (!/^turns?:[A-Za-z0-9.:[\]-]+(?:\?transport=(?:udp|tcp))?$/.test(turn) ||
        !e['turn-user'].value.trim() || !e['turn-pass'].value) throw Error('turn-config');
    iceServers.push({urls:turn,username:e['turn-user'].value.trim(),credential:e['turn-pass'].value});
  }
  return {iceServers};
}
function roomCode() { return e.room.value.trim().toLowerCase(); }
const WAIT_MS = 180_000; // length of the server's waiting-room lease
const CONNECT_MS = 30_000;
function schedule(s, delay, message) {
  clearTimeout(s.timer);
  s.timer = setTimeout(() => { if (session === s) finish(message); }, delay);
}
const roomErrors = {
  room_expired: tr('expired'),
  room_full: tr('full'),
  capacity: tr('capacity'),
  join_timeout: tr('joinTimeout'),
  rate_limited: tr('rateLimit'),
  invalid_room: tr('invalidCode'),
};
function start() {
  if (session) return;
  const wsUrl = endpoint(), room = roomCode();
  if (!wsUrl || !/^[0-9a-f]{32}$/.test(room)) { status(tr('invalidInput')); return; }
  if (!navigator.mediaDevices?.getUserMedia || !globalThis.RTCPeerConnection) { status(tr('unsupported')); return; }
  let options;
  try { options = rtcOptions(); } catch { status(tr('invalidTurn')); return; }
  const s={socket:null,peer:null,stream:null,role:null,ready:false,muted:false,timer:0,candidates:[],queue:Promise.resolve(),options};
  session=s; setControls(); status(tr('connecting'));
  try {
    const socket=s.socket=new WebSocket(wsUrl);
    schedule(s, 15_000, tr('serverTimeout'));
    socket.onopen=()=>{ if(session===s) socket.send(JSON.stringify({type:'join',room})); };
    socket.onclose=()=>{if(session===s) finish(tr('serverClosed'));};
    socket.onerror=()=>{if(session===s) finish(tr('serverError'));};
    socket.onmessage=event=>{
      if (session!==s || typeof event.data!=='string' || event.data.length>65000) return;
      let message;
      try { message=JSON.parse(event.data); } catch { return; }
      if (!message || typeof message !== 'object') return;
      if (message.type==='error' || message.type==='peer-left') {
        void handle(s,message);
        return;
      }
      s.queue=s.queue.then(()=>handle(s,message)).catch(()=>{ if(session===s) finish(tr('peerError')); });
    };
  } catch {
    if (session===s) finish(tr('socketError'));
  }
}
async function prepareAudio(s) {
  try {
    const media=await navigator.mediaDevices.getUserMedia({video:false,audio:{echoCancellation:true,noiseSuppression:true,autoGainControl:true}});
    if (session!==s) { media.getTracks().forEach(t=>t.stop()); return null; }
    s.stream=media;
    setControls();
    const peer=s.peer=new RTCPeerConnection(s.options);
    for (const track of media.getAudioTracks()) peer.addTrack(track,media);
    peer.onicecandidate=ev=>{ if(ev.candidate) signal(s,{candidate:ev.candidate.toJSON()}); };
    peer.ontrack=ev=>{
      if (session!==s || ev.track.kind!=='audio') return;
      e.remote.srcObject=ev.streams[0] ?? new MediaStream([ev.track]);
      e.remote.play().catch(()=>{if(session===s)e['resume-audio'].hidden=false;});
    };
    peer.ondatachannel=ev=>ev.channel.close();
    peer.onconnectionstatechange=()=>{
      if (session!==s) return;
      if (peer.connectionState !== 'connected') clearSafetyCode();
      switch(peer.connectionState) {
        case 'connected':
          clearTimeout(s.timer); status(tr('connected')); void showSafetyCode(s,peer); break;
        case 'disconnected':
          status(tr('reconnecting'));
          clearTimeout(s.timer); s.timer=setTimeout(()=>{ if(session===s) finish(tr('disconnected')); },15000); break;
        case 'failed': finish(tr('iceFailed')); break;
      }
    };
    return peer;
  } catch(err) {
    if (session===s) finish(err?.name==='NotAllowedError' ? tr('micDenied') : tr('micError'));
    return null;
  }
}
async function handle(s,m) {
  if (s!==session) return;
  if(m.type==='joined' && !s.role && ['host','guest'].includes(m.role)){
    s.role=m.role;
    status(tr('waiting'));
    schedule(s, WAIT_MS, tr('waitingTimeout'));
    return;
  }
  if(m.type==='error'){
    if(m.code==='room_expired')e.room.value='';
    finish(roomErrors[m.code] ?? tr('joinRejected'));
    return;
  }
  if(m.type==='peer-left'){e.room.value='';finish(tr('peerEnded'));return;}
  if(m.type==='ready'){
    if(s.ready || !s.role)return;
    s.ready=true;
    status(tr('preparing'));
    schedule(s,CONNECT_MS,tr('audioTimeout'));
    const peer=await prepareAudio(s);
    if(!peer || s!==session)return;
    if(s.role==='host'){const offer=await peer.createOffer(); if(s!==session)return;await peer.setLocalDescription(offer); if(s!==session)return;signal(s,{description:peer.localDescription.toJSON()});}
    return;
  }
  const peer=s.peer;
  if(m.type!=='signal' || !m.signal || !peer || s!==session) return;
  const {description,candidate}=m.signal;
  if(description && ((description.type==='offer'&&s.role==='guest')||(description.type==='answer'&&s.role==='host'))) {
    if (peer.currentRemoteDescription || peer.pendingRemoteDescription) return;
    if(typeof description.sdp!=='string' || !/^m=audio /m.test(description.sdp) ||
       /^m=(?!audio )[a-z]+ /m.test(description.sdp)) throw Error('unexpected-media');
    await peer.setRemoteDescription(description);
    if(s!==session)return;
    for(const p of s.candidates.splice(0)){await peer.addIceCandidate(p);if(s!==session)return;}
    if(description.type==='offer'){const answer=await peer.createAnswer(); if(s!==session)return;await peer.setLocalDescription(answer); if(s===session) signal(s,{description:peer.localDescription.toJSON()});}
  } else if(candidate) {
    if(peer.remoteDescription) await peer.addIceCandidate(candidate);
    else if(s.candidates.length<64) s.candidates.push(candidate);
  }
}
e.generate.onclick=()=>{ const b=new Uint8Array(16);crypto.getRandomValues(b);e.room.value=Array.from(b,v=>v.toString(16).padStart(2,'0')).join('');status(tr('generated')); };
e.copy.onclick=async()=>{if(!/^[0-9a-f]{32}$/.test(roomCode())){status(tr('copyNeedsCode'));return;}try{await navigator.clipboard.writeText(roomCode());status(tr('copied'));}catch{e.room.focus();e.room.select();status(tr('copySelection'));}};
e.start.onclick=start;
e.mute.onclick=()=>{const s=session;if(!s?.stream)return;s.muted=!s.muted;s.stream.getAudioTracks().forEach(t=>{t.enabled=!s.muted;});setControls();};
e.end.onclick=()=>{e.room.value='';finish(tr('ended'));};
e['resume-audio'].onclick=()=>{e.remote.play().then(()=>{e['resume-audio'].hidden=true;}).catch(()=>status(tr('playError')));};
addEventListener('pagehide',()=>finish());
addEventListener('visibilitychange',()=>{if(document.hidden&&session)finish(tr('screenClosed'));});
setControls();
