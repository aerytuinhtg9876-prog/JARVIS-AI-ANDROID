'use strict';

const express = require('express');
const http = require('http');
const path = require('path');
const fs = require('fs/promises');
const crypto = require('crypto');
const { WebSocketServer, WebSocket } = require('ws');

const PORT = Number(process.env.PORT || 3000);
const HOST = '0.0.0.0';
const DATA_DIR = path.resolve(process.env.DATA_DIR || './data');
const DEVICES_FILE = path.join(DATA_DIR, 'devices.json');
const MAX_CALL_SECONDS = Math.max(30, Number(process.env.MAX_CALL_SECONDS || 1800));
const MAX_FRAME_BYTES = 64 * 1024;
const CALL_CONNECT_TIMEOUT_MS = 30_000;
const PING_INTERVAL_MS = 20_000;
const CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789';

const app = express();
app.disable('x-powered-by');
app.use(express.json({ limit: '16kb' }));
app.use((req, res, next) => {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Referrer-Policy', 'same-origin');
  next();
});
const server = http.createServer(app);
const wss = new WebSocketServer({ noServer: true, maxPayload: MAX_FRAME_BYTES, perMessageDeflate: false });
const devices = new Map();
const listeners = new Map();
const calls = new Map();
const rateBuckets = new Map();
let firebaseMessaging = null;

function randomString(length, alphabet) {
  const bytes = crypto.randomBytes(length);
  let out = '';
  for (const b of bytes) out += alphabet[b % alphabet.length];
  return out;
}
function newPairingCode() { return randomString(8, CODE_ALPHABET); }
function newSecret() { return crypto.randomBytes(32).toString('hex'); }
function safeEqual(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string') return false;
  const aa = Buffer.from(a), bb = Buffer.from(b);
  return aa.length === bb.length && crypto.timingSafeEqual(aa, bb);
}
function validCode(code) { return typeof code === 'string' && /^[A-Za-z0-9]{8}$/.test(code); }
function getServerUrl(req) {
  const proto = req.get('x-forwarded-proto')?.split(',')[0] || req.protocol;
  const host = req.get('x-forwarded-host') || req.get('host');
  return `${proto === 'https' ? 'wss' : 'ws'}://${host}`;
}
function clientIp(req) { return req.socket.remoteAddress || 'unknown'; }
function rateLimit(key, max, windowMs) {
  const now = Date.now();
  let bucket = rateBuckets.get(key);
  if (!bucket || now - bucket.start >= windowMs) bucket = { start: now, count: 0 }, rateBuckets.set(key, bucket);
  bucket.count += 1;
  return bucket.count <= max;
}
function jsonError(res, status, error) { return res.status(status).json({ error }); }
async function persistDevices() {
  await fs.mkdir(DATA_DIR, { recursive: true });
  const tmp = `${DEVICES_FILE}.${process.pid}.${crypto.randomBytes(4).toString('hex')}.tmp`;
  await fs.writeFile(tmp, JSON.stringify([...devices.values()], null, 2), { mode: 0o600 });
  await fs.rename(tmp, DEVICES_FILE);
}
async function loadDevices() {
  await fs.mkdir(DATA_DIR, { recursive: true });
  try {
    const parsed = JSON.parse(await fs.readFile(DEVICES_FILE, 'utf8'));
    if (Array.isArray(parsed)) for (const d of parsed) {
      if (d && validCode(d.pairingCode) && typeof d.fcmToken === 'string' && typeof d.deviceSecret === 'string') devices.set(d.pairingCode, d);
    }
  } catch (err) { if (err.code !== 'ENOENT') throw err; }
}
function initFirebase() {
  const raw = process.env.FIREBASE_SERVICE_ACCOUNT;
  if (!raw) return;
  try {
    const admin = require('firebase-admin');
    const serviceAccount = JSON.parse(raw);
    const appInstance = admin.apps.length ? admin.app() : admin.initializeApp({ credential: admin.credential.cert(serviceAccount) });
    firebaseMessaging = appInstance.messaging();
  } catch { console.error('Firebase initialization failed. Check FIREBASE_SERVICE_ACCOUNT JSON.'); }
}
async function sendIncomingCall(device, callId, serverUrl) {
  if (!firebaseMessaging) throw new Error('Firebase is not configured. Set FIREBASE_SERVICE_ACCOUNT to the service-account JSON.');
  await firebaseMessaging.send({ token: device.fcmToken, data: { type: 'incoming_call', callId, serverUrl }, android: { priority: 'high' } });
}
function clearCall(call, reason, notify = true) {
  if (!call || call.closed) return;
  call.closed = true;
  clearTimeout(call.connectTimer); clearTimeout(call.maxTimer);
  for (const ws of [call.caller, call.device]) if (ws && ws.readyState === WebSocket.OPEN) {
    if (notify) { try { ws.send(JSON.stringify({ type: reason })); } catch {} }
    try { ws.close(1000, reason); } catch {}
  }
  calls.delete(call.callId);
}
function sendJson(ws, obj) { if (ws && ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify(obj)); }
function maybeReady(call) {
  if (call.caller && call.device && !call.ready) {
    call.ready = true; clearTimeout(call.connectTimer);
    sendJson(call.caller, { type: 'ready' }); sendJson(call.device, { type: 'ready' });
  }
}
function callsForCode(code) { for (const call of calls.values()) if (call.pairingCode === code && !call.closed) return true; return false; }
function attachSocket(call, role, ws) {
  if (role === 'caller') call.caller = ws; else call.device = ws;
  ws.isAlive = true; ws.on('pong', () => { ws.isAlive = true; });
  ws.on('message', (data, isBinary) => {
    if (call.closed) return;
    const peer = role === 'caller' ? call.device : call.caller;
    if (isBinary) {
      if (data.length > MAX_FRAME_BYTES) return clearCall(call, 'protocol_error');
      if (peer && peer.readyState === WebSocket.OPEN && call.ready) peer.send(data, { binary: true });
      return;
    }
    let message; try { message = JSON.parse(data.toString('utf8')); } catch { return; }
    if (!message || typeof message !== 'object') return;
    if (message.type === 'hangup') return clearCall(call, 'hangup');
    if (message.type === 'status') sendJson(peer, { type: 'status', text: typeof message.text === 'string' ? message.text.slice(0, 200) : '' });
  });
  ws.on('close', () => {
    if (call.closed) return;
    const peer = role === 'caller' ? call.device : call.caller;
    if (peer && peer.readyState === WebSocket.OPEN) sendJson(peer, { type: 'peer_disconnected' });
    clearCall(call, 'call_ended', false);
  });
  ws.on('error', () => { if (!call.closed) clearCall(call, 'connection_error'); });
  maybeReady(call);
}
app.get('/health', (_req, res) => res.json({ ok: true, service: 'jarvis-voice-relay' }));
app.post('/api/register-device', async (req, res) => {
  try {
    const { pairingCode, fcmToken } = req.body || {};
    if (typeof fcmToken !== 'string' || !fcmToken.trim() || fcmToken.length > 4096) return jsonError(res, 400, 'A valid fcmToken is required.');
    if (pairingCode === undefined || pairingCode === null || pairingCode === '') {
      let code; do { code = newPairingCode(); } while (devices.has(code));
      const deviceSecret = newSecret();
      devices.set(code, { pairingCode: code, fcmToken: fcmToken.trim(), deviceSecret });
      await persistDevices();
      return res.status(201).json({ pairingCode: code, deviceSecret });
    }
    if (!validCode(pairingCode)) return jsonError(res, 400, 'pairingCode must be 8 letters/digits.');
    const existing = devices.get(pairingCode);
    if (!existing) return jsonError(res, 404, 'Pairing code not found.');
    if (!safeEqual(existing.deviceSecret, req.get('x-device-secret') || '')) return jsonError(res, 401, 'Invalid device secret.');
    existing.fcmToken = fcmToken.trim(); await persistDevices();
    return res.json({ pairingCode, deviceSecret: existing.deviceSecret });
  } catch { return jsonError(res, 500, 'Could not register device.'); }
});
async function startCall(req, res, testMode) {
  const { pairingCode } = req.body || {};
  const code = testMode ? req.query.code : pairingCode;
  if (!validCode(code)) return jsonError(res, 400, 'A valid 8-character pairingCode is required.');
  if (!rateLimit(`ip:${clientIp(req)}`, 5, 60_000) || !rateLimit(`code:${code}`, 5, 60_000)) return jsonError(res, 429, 'Too many call attempts. Try again in a minute.');
  const device = devices.get(code);
  if (!device) return jsonError(res, 404, 'Unknown pairing code.');
  if (callsForCode(code)) return jsonError(res, 409, 'This device already has an active call.');
  const callId = crypto.randomUUID();
  const call = { callId, pairingCode: code, caller: null, device: null, ready: false, closed: false, createdAt: Date.now() };
  calls.set(callId, call);
  if (!testMode) {
    const listener = listeners.get(code);
    if (listener && listener.readyState === WebSocket.OPEN) {
      sendJson(listener, { type: 'incoming_call', callId });
    } else {
      if (listener) listeners.delete(code);
      try { await sendIncomingCall(device, callId, getServerUrl(req)); }
      catch { calls.delete(callId); return jsonError(res, 503, 'Jarvis is offline.'); }
    }
  }
  call.connectTimer = setTimeout(() => {
    if (!call.device && !call.closed) { sendJson(call.caller, { type: 'unreachable' }); clearCall(call, 'unreachable', false); }
  }, CALL_CONNECT_TIMEOUT_MS);
  call.maxTimer = setTimeout(() => clearCall(call, 'call_ended'), MAX_CALL_SECONDS * 1000);
  return res.status(201).json({ callId });
}
app.post('/api/call/start', (req, res) => startCall(req, res, false));
app.get('/api/dev/start-test', (req, res) => {
  if (process.env.ALLOW_TEST !== 'true') return jsonError(res, 403, 'Test mode is disabled.');
  req.body = {}; return startCall(req, res, true);
});
app.use(express.static(path.join(__dirname, 'public'), { extensions: ['html'], setHeaders(res) { res.setHeader('Cache-Control', 'no-store'); } }));
server.on('upgrade', (req, socket, head) => {
  let url; try { url = new URL(req.url, `http://${req.headers.host || 'localhost'}`); } catch { socket.destroy(); return; }

  if (url.pathname === '/ws/listen') {
    const code = url.searchParams.get('code') || '';
    const device = devices.get(code);
    if (!device || !safeEqual(device.deviceSecret, url.searchParams.get('secret') || '')) {
      socket.write('HTTP/1.1 401 Unauthorized\\r\\n\\r\\n');
      socket.destroy();
      return;
    }
    wss.handleUpgrade(req, socket, head, ws => {
      const old = listeners.get(code);
      if (old && old !== ws) {
        try { old.close(1000, 'replaced'); } catch {}
      }
      listeners.set(code, ws);
      ws.isAlive = true;
      ws.on('pong', () => { ws.isAlive = true; });
      const removeListener = () => {
        if (listeners.get(code) === ws) listeners.delete(code);
      };
      ws.on('close', removeListener);
      ws.on('error', removeListener);
    });
    return;
  }

  const call = calls.get(url.searchParams.get('callId'));
  if (!call || call.closed) { socket.write('HTTP/1.1 404 Not Found\r\n\r\n'); socket.destroy(); return; }
  let role;
  if (url.pathname === '/ws/caller') {
    if (!safeEqual(call.pairingCode, url.searchParams.get('code') || '') || call.caller) { socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n'); socket.destroy(); return; }
    role = 'caller';
  } else if (url.pathname === '/ws/device') {
    const device = devices.get(call.pairingCode);
    if (!device || !safeEqual(device.deviceSecret, url.searchParams.get('secret') || '') || call.device) { socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n'); socket.destroy(); return; }
    role = 'device';
  } else { socket.write('HTTP/1.1 404 Not Found\r\n\r\n'); socket.destroy(); return; }
  wss.handleUpgrade(req, socket, head, ws => attachSocket(call, role, ws));
});
const pingTimer = setInterval(() => {
  for (const ws of wss.clients) {
    if (ws.isAlive === false) { ws.terminate(); continue; }
    ws.isAlive = false; if (ws.readyState === WebSocket.OPEN) ws.ping();
  }
}, PING_INTERVAL_MS);
pingTimer.unref();
async function boot() {
  await loadDevices();
  const fixedPairingCode = process.env.FIXED_PAIRING_CODE;
  const fixedDeviceSecret = process.env.FIXED_DEVICE_SECRET;
  if (fixedPairingCode && fixedDeviceSecret) {
    devices.set(fixedPairingCode, {
      pairingCode: fixedPairingCode,
      fcmToken: 'standby',
      deviceSecret: fixedDeviceSecret
    });
  }
  initFirebase();
  server.listen(PORT, HOST, () => console.log(`Jarvis relay listening on ${HOST}:${PORT}`));
}
boot().catch(err => { console.error('Startup failed:', err.message); process.exit(1); });
process.on('SIGTERM', () => {
  clearInterval(pingTimer);
  for (const call of calls.values()) clearCall(call, 'server_shutdown');
  server.close(() => process.exit(0));
});
