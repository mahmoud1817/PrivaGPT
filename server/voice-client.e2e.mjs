/* Optional host-browser smoke test; no Internet, physical mic, accounts, or real calls. */
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { spawnSync } from 'node:child_process';
import { once } from 'node:events';
import { mkdtemp, readFile, rm } from 'node:fs/promises';
import { createServer } from 'node:https';
import { createRequire } from 'node:module';
import { connect } from 'node:net';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { makeSignalingServer } from './index.mjs';

const work = await mkdtemp(join(tmpdir(), 'privagpt-call-test-'));
const require = createRequire(import.meta.url);
let browser, guestBrowser, host, guest, tls, signaling;
const peers = new Set();
let stage = "setup";
try {
  const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright');
  const key = join(work, 'key.pem');
  const cert = join(work, 'cert.pem');
  assert.equal(spawnSync('openssl', ['req','-x509','-newkey','rsa:2048','-nodes','-keyout',key,'-out',cert,'-days','1','-subj','/CN=127.0.0.1'], {stdio:'ignore'}).status, 0);
  signaling = makeSignalingServer();
  signaling.server.listen(0, '127.0.0.1');
  await once(signaling.server, 'listening');
  const backend = signaling.server.address().port;
  const assets = new URL('../app/src/main/assets/', import.meta.url);
  const html = await readFile(new URL('voice_call.html', assets), 'utf8');
  const htmlEn = html.replace('<html lang="ar" dir="rtl">', '<html lang="en" dir="ltr">');
  const css = await readFile(new URL('voice_call.css', assets));
  const js = await readFile(new URL('voice_call.js', assets));
  const csp = html.match(/http-equiv="Content-Security-Policy" content="([^"]+)"/)?.[1];
  assert.ok(csp && !csp.includes('unsafe-inline'));
  const headers={'Cache-Control':'no-store','X-Content-Type-Options':'nosniff',
    'Content-Security-Policy':csp+"; frame-ancestors 'none'"};
  tls = createServer({key:await readFile(key),cert:await readFile(cert)}, (req,res) => {
    if (req.method !== 'GET') { res.writeHead(403).end(); return; }
    if (req.url === '/ar' || req.url === '/en') {
      res.writeHead(200, {...headers,'Content-Type':'text/html; charset=utf-8'}).end(req.url==='/en'?htmlEn:html);
    } else if (req.url === '/voice_call.js') {
      res.writeHead(200, {...headers,'Content-Type':'text/javascript; charset=utf-8'}).end(js);
    } else if (req.url === '/voice_call.css') {
      res.writeHead(200, {...headers,'Content-Type':'text/css; charset=utf-8'}).end(css);
    } else res.writeHead(403).end();
  });
  tls.on('upgrade', (req, downstream, head) => {
    if (req.url !== '/signal') { downstream.destroy(); return; }
    const upstream = connect(backend,'127.0.0.1');
    peers.add(downstream); peers.add(upstream);
    const close = () => {downstream.destroy();upstream.destroy();peers.delete(downstream);peers.delete(upstream);};
    downstream.on('error',close); upstream.on('error',close);
    downstream.on('close',close); upstream.on('close',close);
    upstream.on('connect',()=>{
      const raw = ['GET /signal HTTP/1.1'];
      for(let i=0;i<req.rawHeaders.length;i+=2) raw.push(req.rawHeaders[i]+': '+req.rawHeaders[i+1]);
      upstream.write(raw.join('\r\n')+'\r\n\r\n');
      if(head.length)upstream.write(head);
      downstream.pipe(upstream).pipe(downstream);
    });
  });
  tls.listen(0,'127.0.0.1');
  await once(tls,'listening');
  const hostname = '127.0.0.1:'+tls.address().port;
  const options={
    executablePath:process.env.CHROMIUM || undefined,
    headless:true,
    args:['--no-sandbox','--allow-loopback-in-peer-connection','--disable-features=WebRtcHideLocalIpsWithMdns','--ignore-certificate-errors','--use-fake-device-for-media-stream','--use-fake-ui-for-media-stream']
  };
  browser = await chromium.launch(options);
  guestBrowser = await chromium.launch(options);
  console.log(`Chromium ${browser.version()} · two isolated browser processes · loopback · fake microphones`);
  host=await (await browser.newContext({ignoreHTTPSErrors:true,permissions:['microphone']})).newPage();
  guest=await (await guestBrowser.newContext({ignoreHTTPSErrors:true,permissions:['microphone']})).newPage();
  const issues=[];
  for(const p of [host,guest]) {
    p.on('pageerror',x=>issues.push(x.message));
    await p.addInitScript(() => {
      const getMedia=navigator.mediaDevices.getUserMedia.bind(navigator.mediaDevices);
      globalThis.micRequests=0;
      navigator.mediaDevices.getUserMedia=(...args) => { globalThis.micRequests++;return getMedia(...args); };
    });
    const arabic = p === host;
    await p.setViewportSize({width:320,height:720});
    await p.goto('https://'+hostname+(arabic?'/ar':'/en'));
    assert.equal(await p.locator('html').getAttribute('dir'),arabic?'rtl':'ltr');
    assert.equal(await p.locator('#start').innerText(),arabic?'ابدأ / انضم':'Start / Join');
    // Emulate larger font, rather than scaling the page image: layout must reflow.
    const dimensions = await p.evaluate(() => {
      document.documentElement.style.fontSize='200%';
      document.getElementById('network').open = true;
      const targets=Array.from(document.querySelectorAll('button:not([hidden]), input:not([type=checkbox]), summary, .stun-label'));
      return {scroll:document.documentElement.scrollWidth, width:innerWidth,
        smallest:Math.min(...targets.map(x=>Math.min(x.getBoundingClientRect().height,x.getBoundingClientRect().width)))};
    });
    assert.ok(dimensions.scroll<=dimensions.width,JSON.stringify(dimensions));
    assert.ok(dimensions.smallest>=48,JSON.stringify(dimensions));
    await p.locator('#endpoint').fill('wss://'+hostname+'/signal');
  }
  const example = await host.evaluate(async()=> {
    const fp = (octet, alg='sha-256', size=32) => 'a=fingerprint:'+alg+' '+Array(size).fill(octet).join(':');
    const sdp = (...lines) => ['v=0','m=audio 9 UDP/TLS/RTP/SAVPF 111',...lines].join('\r\n');
    const a=sdp(fp('aa')), b=sdp(fp('11'));
    return {
      codes:[await deriveSafetyCode(a,b),await deriveSafetyCode(b,a),await deriveSafetyCode(sdp(fp('AA'),fp('aa')),b)],
      rejected:await Promise.all([
        deriveSafetyCode(sdp(),b),deriveSafetyCode(a,a),
        deriveSafetyCode(sdp(fp('aa','sha-1')),b),deriveSafetyCode(sdp(fp('aa','sha-256',31)),b),
        deriveSafetyCode(sdp(fp('aa'),fp('bb')),b),deriveSafetyCode(a,sdp(fp('11'),'m=video 9 UDP/TLS/RTP/SAVPF 111')),
        deriveSafetyCode(a,sdp(fp('11'),'m=audio 9 UDP/TLS/RTP/SAVPF 111')),
        deriveSafetyCode(a,sdp(fp('11'),'a=fingerprint:sha-256')),
        deriveSafetyCode(a,sdp(fp('11')).replace('audio 9','audio 0'))
      ])
    };
  });
  const vector = createHash('sha256')
    .update('PrivaGPT-call-sas-v1\n'+'11'.repeat(32)+'\n'+'aa'.repeat(32))
    .digest().readUIntBE(0,6) % 1_000_000;
  assert.deepEqual(example.codes,Array(3).fill(String(vector).padStart(6,'0')));
  assert.deepEqual(example.rejected,Array(9).fill(null));
  stage = 'invite';
  await host.locator('#generate').click();
  const code=await host.locator('#room').inputValue();
  assert.match(code,/^[0-9a-f]{32}$/);
  await host.locator('#start').click();
  await host.waitForFunction(()=>document.getElementById('status').textContent.includes('في انتظار'),null,{timeout:10000});
  assert.equal(await host.evaluate(()=>micRequests),0,'host is not recording while waiting alone');
  assert.equal(await host.locator('#mute').isDisabled(),true);
  assert.equal(await host.locator('#sas').isHidden(),true,'no SAS before the audio connection');
  await guest.locator('#room').fill(code);
  await guest.locator('#start').click();
  stage = 'ICE/audio';
  for(const p of [host,guest]){
    await p.waitForFunction(expected=>document.getElementById('status').textContent===expected,p===host?'المكالمة متصلة.':'Call connected.',{timeout:22000});
    await p.waitForFunction(async()=>{
      if(!session?.peer || !document.getElementById('remote').srcObject) return false;
      const stats=await session.peer.getStats();
      return [...stats.values()].some(s=>s.type==='inbound-rtp'&&s.kind==='audio'&&s.bytesReceived>0);
    },null,{timeout:10000});
  }
  stage = 'SAS/audio cleanup';
  await Promise.all([host,guest].map(p=>p.locator('#sas-code').waitFor({state:'visible'})));
  const hostSafetyCode=await host.locator('#sas-code').textContent();
  assert.match(hostSafetyCode,/^\d{6}$/);
  assert.equal(await guest.locator('#sas-code').textContent(),hostSafetyCode);
  assert.match(await host.locator('#sas-help').textContent(),/وسيلة موثوقة منفصلة/);
  assert.match(await guest.locator('#sas-help').textContent(),/separate trusted channel/);
  for (const p of [host,guest]) assert.equal(await p.evaluate(()=>micRequests),1);
  await host.locator('#mute').click();
  assert.equal(await host.locator('#mute').getAttribute('aria-pressed'),'true');
  const hostTrack=await host.evaluate(()=>{globalThis.testTrack=session.stream.getAudioTracks()[0];return testTrack.enabled;});
  assert.equal(hostTrack,false);
  await host.locator('#end').click();
  await guest.waitForFunction(()=>document.getElementById('status').textContent.includes('The other person ended the call'));
  assert.equal(await host.evaluate(()=>testTrack.readyState),'ended');
  assert.equal(await guest.evaluate(()=>session===null),true);
  for (const p of [host,guest]) {
    assert.equal(await p.locator('#sas').isHidden(),true,'SAS removed after hang-up');
    assert.equal(await p.locator('#sas-code').textContent(),'');
  }
  assert.equal(await guest.locator('#room').inputValue(),'');
  await guest.locator('#room').fill(code);
  await guest.locator('#start').click();
  await guest.waitForFunction(()=>document.getElementById('status').textContent.includes('The invite expired'));
  assert.equal(await guest.locator('#room').inputValue(),'');
  assert.equal(await guest.evaluate(()=>micRequests),1,'expired invite never opens mic');
  assert.equal(await guest.locator('#sas').isHidden(),true,'expired invite never shows an old SAS');
  assert.deepEqual(issues,[]);
  console.log('PASS: two isolated Chromium peers exchanged audio via WSS signaling; locale/direction, touch targets, font reflow, mute, hang-up, expired invite, matching call-bound SAS, malformed SDP rejection and track cleanup verified.');
} catch(error) {
  console.error({ stage });
  for (const p of [host, guest]) if (p) console.error(await p.evaluate(async () => {
    const peer = session?.peer;
    const stats = peer ? await peer.getStats() : null;
    const localCandidates = {};
    const remoteCandidates = {};
    let route = null;
    for (const item of stats?.values() || []) {
      if (item.type === 'local-candidate' || item.type === 'remote-candidate') {
        const counts = item.type === 'local-candidate' ? localCandidates : remoteCandidates;
        const kind = item.candidateType || 'unknown';
        counts[kind] = (counts[kind] || 0) + 1;
      }
      if (item.type === 'transport' && item.selectedCandidatePairId) {
        const pair = stats.get(item.selectedCandidatePairId);
        const local = stats.get(pair?.localCandidateId);
        const remote = stats.get(pair?.remoteCandidateId);
        route = [local?.candidateType, remote?.candidateType, local?.protocol];
      }
    }
    // Do not dump SDP, ICE addresses, invite text, or signaling payloads.
    return {
      visibility: document.visibilityState,
      connection: peer?.connectionState, ice: peer?.iceConnectionState,
      gathering: peer?.iceGatheringState,
      descriptions: [peer?.localDescription?.type, peer?.remoteDescription?.type],
      localCandidates, remoteCandidates, route
    };
  }).catch(() => null));
  throw error;
} finally {
  if(browser)await browser.close();
  if(guestBrowser)await guestBrowser.close();
  for(const peer of peers) peer.destroy();
  if(tls)await new Promise(resolve=>tls.close(resolve));
  if(signaling)await signaling.shutdown();
  await rm(work,{recursive:true,force:true});
}
