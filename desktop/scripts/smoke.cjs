const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const crypto = require('node:crypto');
const root = path.resolve(__dirname, '..');

function run(file, extra, resolve) {
  const context = vm.createContext({
    Buffer, console, setTimeout, clearTimeout, process, URL,
    __dirname: root,
    require: resolve,
    ...extra
  });
  vm.runInContext(fs.readFileSync(path.join(root, file), 'utf8'), context, { filename: file });
  return context;
}

const handlers = new Map();
const electron = {
  app: {
    setName(name) { assert.equal(name, 'Q'); },
    requestSingleInstanceLock: () => true,
    on() {},
    whenReady: () => ({ then() {} })
  },
  ipcMain: { handle(name, cb) { handlers.set(name, cb); } }
};
const transferContext = run('transfer.js', { module: { exports: {} } },
  name => name === 'qrcode' ? {} : require(name));
const transfer = transferContext.module.exports;
const main = run('main.js', {}, name => {
  if (name === 'electron') return electron;
  if (name === 'qrcode') return {};
  if (name === './transfer') return transfer;
  return require(name);
});

vm.runInContext('config = newConfig(); setupIpc();', main);
const pairing = vm.runInContext('JSON.stringify(pairingPayload())', main);
const config = JSON.parse(pairing);
assert.equal(config.app, 'airbridge-desktop');
assert.equal(config.v, 1);
assert.match(config.topic, /^airbridge-[0-9a-f]{24}$/);
assert.equal(Buffer.from(config.key, 'base64').length, 32);
const payload = { title: '本地测试', body: '并未向网络发送', type: 'test' };
const iv = crypto.randomBytes(12);
const cipher = crypto.createCipheriv('aes-256-gcm', Buffer.from(config.key, 'base64'), iv);
const data = Buffer.concat([cipher.update(JSON.stringify(payload), 'utf8'), cipher.final(), cipher.getAuthTag()]);
main.envelope = JSON.stringify({ airbridge: 1, iv: iv.toString('base64'), data: data.toString('base64') });
assert.deepEqual(JSON.parse(vm.runInContext('JSON.stringify(decryptEnvelope(envelope))', main)), payload);
main.envelope = main.envelope.replace('"airbridge":1', '"airbridge":2');
assert.equal(vm.runInContext('decryptEnvelope(envelope)', main), null);

assert.deepEqual(JSON.parse(JSON.stringify(transfer.parseTransferInput(
  'airbridge://transfer?host=192.168.1.5&port=8787&code=123456', ''
))), { host: '192.168.1.5', port: 8787, code: '123456' });
assert.equal(transfer.parseTransferInput('192.168.1.5:8787', 'bad'), null);

let bridge;
const rendererChannels = new Set();
run('preload.js', {}, name => {
  assert.equal(name, 'electron');
  return {
    contextBridge: { exposeInMainWorld(name, value) { assert.equal(name, 'airbridge'); bridge = value; } },
    ipcRenderer: { invoke(channel) { rendererChannels.add(channel); }, on() {}, removeListener() {} }
  };
});
for (const method of Object.keys(bridge)) {
  if (!method.startsWith('on')) bridge[method]();
}
assert.deepEqual([...rendererChannels].sort(), [...handlers.keys()].sort());
assert.equal([...handlers.keys()].some(name => /^(feedback|update):/.test(name)), false);
assert.equal(['getUpdateState', 'sendFeedback', 'installUpdate'].some(key => key in bridge), false);
const script = fs.readFileSync(path.join(root, 'renderer/app.js'), 'utf8');
const html = fs.readFileSync(path.join(root, 'renderer/index.html'), 'utf8');
for (const [, method] of script.matchAll(/window\.airbridge\.([a-zA-Z]+)/g)) {
  assert.ok(method in bridge, method);
}
const ids = new Set([...html.matchAll(/\bid="([^"]+)"/g), ...script.matchAll(/\bid="([^"]+)"/g)].map(m => m[1]));
for (const [, id] of script.matchAll(/\$\('([^']+)'\)/g)) assert.ok(ids.has(id), id);
console.log('Desktop smoke passed: Q identity, legacy pairing + AES-GCM, LAN link parsing, IPC bridge and renderer references. No network requests made.');
