'use strict';

const express    = require('express');
const http       = require('http');
const WebSocket  = require('ws');
const path       = require('path');
const os         = require('os');

// Node 18+ tiene fetch nativo; apunta al Spring Boot con WhatsApp
const SPRING_BOOT_URL = process.env.SPRING_BOOT_URL || 'http://localhost:3000';

const app    = express();
const server = http.createServer(app);
const wss    = new WebSocket.Server({ server });

app.use(express.json());
app.use(express.static(path.join(__dirname, 'public')));

// ── Estado global ──────────────────────────────────────────────
const androidClients = new Set();   // WebSocket connections del Android
const webClients     = new Set();   // WebSocket connections del navegador
const sentLog        = [];          // historial de notificaciones enviadas

const FAKE_NAMES = [
  'Carlos García', 'María López', 'Pedro Sánchez', 'Ana Torres',
  'Luis Ramírez',  'Carmen Vega', 'Roberto Cruz',  'Diana Flores',
  'José Aim*',     'Kath* Rod*',  'Alex Paredes',  'Valeria Cueva',
];
const FAKE_AMOUNTS = [0.10, 0.50, 1.00, 5.00, 10.00, 15.50, 20.00, 25.00, 50.00, 100.00, 150.00, 200.00];

// ── Helpers ────────────────────────────────────────────────────
function broadcast(clients, data) {
  const msg = JSON.stringify(data);
  clients.forEach(ws => { if (ws.readyState === WebSocket.OPEN) ws.send(msg); });
}

function buildText(pattern, pagador, monto, codigo) {
  const fmt = Number(monto).toFixed(2);
  switch (pattern) {
    case 'p1':   return `${pagador} te envió S/ ${fmt}`;
    case 'p2':   return `Recibiste S/ ${fmt} de ${pagador}`;
    case 'p3':   return `Yapeo recibido de ${pagador} por S/ ${fmt}`;
    case 'p4':   return `${pagador} - S/${fmt}`;
    default:     return `${pagador} te envió un pago por S/ ${fmt}. El cód. de seguridad es: ${codigo || Math.floor(Math.random()*900+100)}`;
  }
}

function buildTitle(pattern) {
  return (pattern === 'p3' || pattern === 'p4') ? 'Yapeo' : 'Recibiste un Yapeo';
}

function pushToAndroid(title, text) {
  let delivered = 0;
  const payload = JSON.stringify({ type: 'notify', title, text });
  androidClients.forEach(ws => {
    if (ws.readyState === WebSocket.OPEN) { ws.send(payload); delivered++; }
  });
  return delivered;
}

function addToLog(entry) {
  sentLog.push(entry);
  if (sentLog.length > 200) sentLog.shift();
  broadcast(webClients, { type: 'log_entry', entry });
}

function getLocalIp() {
  const ifaces = os.networkInterfaces();
  for (const iface of Object.values(ifaces)) {
    for (const info of iface) {
      if (info.family === 'IPv4' && !info.internal) return info.address;
    }
  }
  return 'localhost';
}

// ── WebSocket Server ───────────────────────────────────────────
wss.on('connection', (ws, req) => {
  const isAndroid = req.headers['x-client-type'] === 'android';
  const deviceName = req.headers['x-device-name'] || 'Android';

  if (isAndroid) {
    androidClients.add(ws);
    console.log(`\n📱 Android conectado: ${deviceName} | Total: ${androidClients.size}`);
    broadcast(webClients, { type: 'status', androidDevices: androidClients.size, deviceName });
  } else {
    webClients.add(ws);
    ws.send(JSON.stringify({ type: 'status', androidDevices: androidClients.size }));
    ws.send(JSON.stringify({ type: 'log_history', items: sentLog.slice(-50).reverse() }));
  }

  ws.on('message', raw => {
    try {
      const msg = JSON.parse(raw.toString());

      if (msg.type === 'trigger') {
        const title     = buildTitle(msg.pattern);
        const text      = buildText(msg.pattern, msg.pagador, msg.monto, msg.codigo);
        const delivered = pushToAndroid(title, text);
        const entry = {
          id: Date.now(), ts: new Date().toLocaleTimeString('es-PE'),
          title, text, pattern: msg.pattern || 'real',
          pagador: msg.pagador, monto: msg.monto, delivered,
        };
        addToLog(entry);
        ws.send(JSON.stringify({ type: 'ack', ok: true, delivered, title, text }));
        console.log(`📤 [${entry.ts}] ${delivered} dispositivo(s) ← "${text}"`);
      }

      if (msg.type === 'random') {
        const pagador = FAKE_NAMES[Math.floor(Math.random() * FAKE_NAMES.length)];
        const monto   = FAKE_AMOUNTS[Math.floor(Math.random() * FAKE_AMOUNTS.length)];
        const pattern = ['real','p1','p2','p3','p4'][Math.floor(Math.random()*5)];
        const titulo  = buildTitle(pattern);
        const texto   = buildText(pattern, pagador, monto, null);
        const delivered = pushToAndroid(titulo, texto);
        const entry = {
          id: Date.now(), ts: new Date().toLocaleTimeString('es-PE'),
          title: titulo, text: texto, pattern,
          pagador, monto, delivered,
        };
        addToLog(entry);
        ws.send(JSON.stringify({ type: 'ack', ok: true, delivered, title: titulo, text: texto, pagador, monto }));
      }
    } catch (e) { console.error('WS parse error:', e.message); }
  });

  ws.on('close', () => {
    const wasAndroid = androidClients.delete(ws);
    webClients.delete(ws);
    if (wasAndroid) {
      console.log(`📴 Android desconectado | Restantes: ${androidClients.size}`);
      broadcast(webClients, { type: 'status', androidDevices: androidClients.size });
    }
  });

  ws.on('error', err => console.error('WS error:', err.message));
});

// ── REST API ───────────────────────────────────────────────────
app.post('/api/notify', (req, res) => {
  const { pagador = 'Juan Pérez', monto = 50, pattern = 'real', codigo } = req.body;
  const title     = buildTitle(pattern);
  const text      = buildText(pattern, pagador, monto, codigo);
  const delivered = pushToAndroid(title, text);
  const entry = {
    id: Date.now(), ts: new Date().toLocaleTimeString('es-PE'),
    title, text, pattern, pagador, monto, delivered,
  };
  addToLog(entry);
  console.log(`📤 REST [${entry.ts}] ${delivered} dispositivo(s) ← "${text}"`);
  res.json({ ok: true, delivered, androidDevices: androidClients.size, title, text });
});

app.post('/api/notify/random', (req, res) => {
  const pagador   = FAKE_NAMES[Math.floor(Math.random() * FAKE_NAMES.length)];
  const monto     = FAKE_AMOUNTS[Math.floor(Math.random() * FAKE_AMOUNTS.length)];
  const pattern   = ['real','p1','p2','p3','p4'][Math.floor(Math.random()*5)];
  const title     = buildTitle(pattern);
  const text      = buildText(pattern, pagador, monto, null);
  const delivered = pushToAndroid(title, text);
  const entry = {
    id: Date.now(), ts: new Date().toLocaleTimeString('es-PE'),
    title, text, pattern, pagador, monto, delivered,
  };
  addToLog(entry);
  res.json({ ok: true, delivered, pagador, monto, pattern, title, text });
});

app.get('/api/status', (_req, res) => {
  res.json({ androidDevices: androidClients.size, webClients: webClients.size, logCount: sentLog.length });
});

app.get('/api/log', (_req, res) => {
  res.json(sentLog.slice(-100).reverse());
});

// ── Ingest endpoint (recibe pagos parseados desde el Android) ──
const ingestLog = [];
app.post('/api/v1/pagos/ingest', async (req, res) => {
  const pago = req.body;
  const entry = { ...pago, receivedAt: new Date().toISOString() };
  ingestLog.push(entry);
  if (ingestLog.length > 500) ingestLog.shift();
  console.log(`📥 INGEST [${entry.receivedAt}] tipo=${pago.tipo} monto=${pago.monto} pagador=${pago.pagador}`);
  broadcast(webClients, { type: 'ingest', entry });

  // ── Reenviar al Spring Boot para que dispare la notificación de WhatsApp ──
  try {
    const springRes = await fetch(`${SPRING_BOOT_URL}/api/v1/pagos/ingest`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-Device-Id':  pago.dispositivoId || 'fake-hub',
        'X-Tenant-Id':  pago.tenantId      || 'tenant-demo-001',
      },
      body: JSON.stringify(pago),
    });
    console.log(`   ↪ Spring Boot: ${springRes.status} ${springRes.ok ? '✅ WhatsApp notificado' : '⚠️ error'}`);
  } catch (err) {
    console.error(`   ↪ Spring Boot no disponible: ${err.message}`);
  }

  res.json({ ok: true, id: pago.id });
});

app.get('/api/v1/pagos/ingest', (_req, res) => {
  res.json(ingestLog.slice(-100).reverse());
});

// Vincular dispositivo (stub)
app.post('/api/v1/pagos/dispositivos/vincular', (req, res) => {
  const { dispositivoId } = req.body;
  console.log(`🔗 Dispositivo vinculado: ${dispositivoId}`);
  res.json({ ok: true, tenantId: 'tenant-demo-001', token: `token-${Date.now()}` });
});

// ── Start ──────────────────────────────────────────────────────
const PORT = process.env.PORT || 4000;
const localIp = getLocalIp();

server.listen(PORT, '0.0.0.0', () => {
  console.log('\n╔══════════════════════════════════════════════╗');
  console.log('║  🟣  Fake Yape Notification Hub              ║');
  console.log('╠══════════════════════════════════════════════╣');
  console.log(`║  Web UI  →  http://localhost:${PORT}            ║`);
  console.log(`║  Red     →  http://${localIp}:${PORT}      ║`);
  console.log(`║  WS      →  ws://${localIp}:${PORT}        ║`);
  console.log('╚══════════════════════════════════════════════╝');
  console.log('\n📱 Esperando conexión del Android...\n');
});

