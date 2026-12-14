/*
 * Mars Phone relay server.
 *
 * Phones connect over plain TCP and exchange one JSON object per line. Every player is verified with
 * Mojang's session server (the same check real Minecraft servers use), so nobody can pretend to be
 * someone else. Messages to players who are offline are kept (queue.json) and delivered when they
 * connect. No npm packages needed: run with `node index.js`.
 *
 * Port: the SERVER_PORT environment variable (set by Pterodactyl panels such as Wispbyte), or the
 * first command line argument, or 25565.
 */
'use strict';
const net = require('net');
const https = require('https');
const crypto = require('crypto');
const fs = require('fs');
const path = require('path');

const PORT = parseInt(process.env.SERVER_PORT || process.argv[2] || '12361', 10);
const QUEUE_FILE = path.join(__dirname, 'queue.json');
const MAX_LINE = 1024 * 1024;          // 1 MB per message (photos)
const MAX_QUEUED_PER_USER = 300;
const QUEUE_DAYS = 7;
const RATE_PER_SEC = 60;

const online = new Map();              // uuid -> connection
let queue = {};                        // uuid -> [{from, name, body, at}]
try { queue = JSON.parse(fs.readFileSync(QUEUE_FILE, 'utf8')); } catch (e) { queue = {}; }

let saveTimer = null;
function saveQueue() {
  if (saveTimer) return;
  saveTimer = setTimeout(() => {
    saveTimer = null;
    const cutoff = Date.now() - QUEUE_DAYS * 86400000;
    for (const k of Object.keys(queue)) {
      queue[k] = queue[k].filter(m => m.at > cutoff);
      if (!queue[k].length) delete queue[k];
    }
    fs.writeFile(QUEUE_FILE, JSON.stringify(queue), () => {});
  }, 2000);
}

function log(...a) { console.log(new Date().toISOString().slice(11, 19), ...a); }

function hasJoined(name, serverId) {
  return new Promise(resolve => {
    const url = 'https://sessionserver.mojang.com/session/minecraft/hasJoined?username=' +
      encodeURIComponent(name) + '&serverId=' + encodeURIComponent(serverId);
    https.get(url, res => {
      let body = '';
      res.on('data', d => body += d);
      res.on('end', () => {
        if (res.statusCode !== 200) return resolve(null);
        try { resolve(JSON.parse(body)); } catch (e) { resolve(null); }
      });
    }).on('error', () => resolve(null));
  });
}

function dashed(hex) {
  return hex.replace(/^(\w{8})(\w{4})(\w{4})(\w{4})(\w{12})$/, '$1-$2-$3-$4-$5').toLowerCase();
}

function send(conn, obj) {
  if (!conn.destroyed) conn.write(JSON.stringify(obj) + '\n');
}

net.createServer(conn => {
  conn.setNoDelay(true);
  conn.setKeepAlive(true, 30000);
  const state = { uuid: null, name: null, challenge: null, buf: '', tokens: RATE_PER_SEC, last: Date.now(), seen: Date.now() };

  conn.on('data', chunk => {
    state.buf += chunk.toString('utf8');
    if (state.buf.length > MAX_LINE * 2) return conn.destroy();
    let i;
    while ((i = state.buf.indexOf('\n')) >= 0) {
      const line = state.buf.slice(0, i);
      state.buf = state.buf.slice(i + 1);
      if (!line.trim()) continue;
      if (line.length > MAX_LINE) return conn.destroy();
      // simple rate limit
      const now = Date.now();
      state.tokens = Math.min(RATE_PER_SEC * 2, state.tokens + (now - state.last) / 1000 * RATE_PER_SEC);
      state.last = now;
      state.seen = now;
      if (--state.tokens < 0) continue;
      let m;
      try { m = JSON.parse(line); } catch (e) { continue; }
      handle(conn, state, m).catch(err => log('error', err && err.message));
    }
  });
  conn.on('error', () => {});
  conn.on('close', () => {
    if (state.uuid && online.get(state.uuid) === conn) {
      online.delete(state.uuid);
      log('left', state.name);
    }
  });
  const idle = setInterval(() => {
    if (Date.now() - state.seen > 90000) conn.destroy();
  }, 30000);
  conn.on('close', () => clearInterval(idle));
}).listen(PORT, () => log('Mars Phone relay listening on port', PORT));

async function handle(conn, state, m) {
  switch (m.t) {
    case 'hello': {
      // step 1: the phone says who it is; we hand out a one-time server id for Mojang's check
      if (typeof m.name !== 'string' || !/^\w{2,16}$/.test(m.name)) return conn.destroy();
      state.name = m.name;
      state.challenge = crypto.randomBytes(12).toString('hex');
      send(conn, { t: 'challenge', id: state.challenge });
      break;
    }
    case 'auth': {
      // step 2: the phone told Mojang it "joined" our server id; Mojang confirms who it really is
      if (!state.challenge) return conn.destroy();
      const profile = await hasJoined(state.name, state.challenge);
      state.challenge = null;
      if (!profile || !profile.id) {
        send(conn, { t: 'denied', reason: 'Could not verify your Minecraft account' });
        return conn.end();
      }
      state.uuid = dashed(profile.id);
      state.name = profile.name;
      const old = online.get(state.uuid);
      if (old && old !== conn) old.destroy();
      online.set(state.uuid, conn);
      send(conn, { t: 'ok', uuid: state.uuid, name: state.name });
      log('joined', state.name);
      const waiting = queue[state.uuid];
      if (waiting) {
        for (const q of waiting) send(conn, { t: 'msg', from: q.from, name: q.name, body: q.body, at: q.at });
        delete queue[state.uuid];
        saveQueue();
      }
      break;
    }
    case 'send': {
      if (!state.uuid || typeof m.to !== 'string' || typeof m.body !== 'string') return;
      const to = m.to.toLowerCase();
      const msg = { t: 'msg', from: state.uuid, name: state.name, body: m.body, at: Date.now() };
      const target = online.get(to);
      if (target) {
        send(target, msg);
      } else if (!m.live) {
        // offline: keep it (calls are "live" and aren't kept)
        const list = queue[to] || (queue[to] = []);
        list.push({ from: msg.from, name: msg.name, body: msg.body, at: msg.at });
        while (list.length > MAX_QUEUED_PER_USER) list.shift();
        saveQueue();
      }
      if (m.id) send(conn, { t: 'sent', id: m.id, online: !!target });
      break;
    }
    case 'online': {
      // which of these players are connected right now (for online dots)
      if (!state.uuid || !Array.isArray(m.ids)) return;
      const ids = m.ids.slice(0, 500).filter(id => typeof id === 'string' && online.has(id.toLowerCase()));
      send(conn, { t: 'online', ids });
      break;
    }
    case 'ping':
      send(conn, { t: 'pong' });
      break;
    default:
      break;
  }
}
