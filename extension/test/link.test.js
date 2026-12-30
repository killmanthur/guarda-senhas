import assert from 'node:assert/strict';
import { test } from 'node:test';
import * as box from '../lib/crypto.js';
import { Link, pcFile, phoneFile } from '../lib/link.js';

const DAY = 24 * 60 * 60 * 1000;

class FakeDrive {
  files = new Map();
  version = 0;
  offline = false;
  #check() { if (this.offline) throw new Error('sem internet'); }
  async list(names) { this.#check(); return names.filter((name) => this.files.has(name)).map((name) => ({ name, ...this.files.get(name) })); }
  async read({ name }) { this.#check(); return this.files.get(name).content; }
  async write(name, content) { this.#check(); this.files.set(name, { content, modifiedTime: String(++this.version) }); }
  async delete({ name }) { this.#check(); this.files.delete(name); }
}

/** O lado do celular, com as mesmas contas: a chave privada é que muda de dono. */
class FakePhone {
  constructor(drive, qr) {
    this.drive = drive;
    const bytes = box.decode(qr.slice(4).replaceAll('-', '+').replaceAll('_', '/'));
    this.id = box.hex(bytes.slice(0, 16));
    this.secret = bytes.slice(16, 48);
    this.pcKey = bytes.slice(48, 113);
    this.number = new TextDecoder().decode(bytes.slice(113, 116));
    this.name = new TextDecoder().decode(bytes.slice(116));
  }

  async trust(expiresAt) {
    const pair = await box.newKeyPair();
    // Na ordem do PC: a chave pública dele vem primeiro no rótulo.
    const theirs = await crypto.subtle.importKey('raw', this.pcKey, { name: 'ECDH', namedCurve: 'P-256' }, false, []);
    const shared = await crypto.subtle.deriveBits({ name: 'ECDH', public: theirs }, pair.privateKey, 256);
    const ikm = await crypto.subtle.importKey('raw', shared, 'HKDF', false, ['deriveKey']);
    const key = (use) => crypto.subtle.deriveKey({
      name: 'HKDF', hash: 'SHA-256', salt: this.secret,
      info: new TextEncoder().encode(`guarda-senhas/pc/v1/${use}|${box.encode(this.pcKey)}|${box.encode(pair.publicKey)}`),
    }, ikm, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
    Object.assign(this, { publicKey: pair.publicKey, vaultKey: await key('vault'), changesKey: await key('changes'), expiresAt });
  }

  async send(entries, writtenAt, answers = []) {
    const content = JSON.stringify({ entries, expiresAt: this.expiresAt, writtenAt, answers });
    const vault = await box.seal(this.vaultKey, 'vault', this.id, content);
    await this.drive.write(phoneFile(this.id), JSON.stringify({ version: 1, publicKey: box.encode(this.publicKey), vault }));
  }

  async readRequest(part, key) {
    const file = JSON.parse(this.drive.files.get(pcFile(this.id)).content);
    return JSON.parse(await box.open(key, part, this.id, file[part]));
  }
}

async function connected() {
  const drive = new FakeDrive();
  let saved;
  // structuredClone, como o IndexedDB: mexer no que foi lido não muda o que está guardado.
  const store = {
    get: async () => saved && structuredClone(saved), set: async (link) => { saved = structuredClone(link); }, clear: async () => { saved = undefined; },
  };
  const clock = { now: 1000 };
  let last = Promise.resolve();
  const lock = (action) => (last = last.catch(() => {}).then(action));
  const link = new Link(store, drive, { now: () => clock.now, lock });
  await link.pair('Chrome · Teste');
  const shown = await link.load();
  const phone = new FakePhone(drive, shown.qr);
  assert.equal(phone.number, shown.number);
  assert.equal(phone.name, 'Chrome · Teste');
  await phone.trust(clock.now + 15 * DAY);
  await phone.send([{ id: 'a', title: 'GitHub', password: 'segredo' }], 10);
  await link.poll();
  return { drive, link, phone, clock, state: () => saved };
}

test('conecta pelo QR code e recebe o cofre', async () => {
  const { link, state } = await connected();
  const { status, entries } = await link.load();
  assert.equal(status, 'open');
  assert.equal(entries[0].password, 'segredo');
  assert.ok(!JSON.stringify(state()).includes('segredo'));
  assert.equal(state().session.keys.vault.extractable, false);
});

test('tranca depois de 15 dias e só abre com outra aprovação', async () => {
  const { link, phone, clock, state } = await connected();
  clock.now += 15 * DAY;
  assert.equal((await link.load()).status, 'locked');
  assert.equal(state().vault, null);
  // O arquivo antigo, ainda no Drive, não abre mais.
  await link.poll();
  assert.equal((await link.load()).status, 'locked');

  await link.ask();
  const { status, number } = await link.load();
  assert.equal(status, 'asking');
  const request = await phone.readRequest('open', await box.pairingKey(phone.secret, 'open'));
  assert.deepEqual([request.number, request.seq], [number, 2]);
  await link.poll();
  assert.equal((await link.load()).status, 'asking');

  phone.pcKey = box.decode(request.publicKey);
  await phone.trust(clock.now + 15 * DAY);
  await phone.send([], 20);
  await link.poll();
  assert.equal((await link.load()).status, 'open');
});

test('mostra que o pedido foi recusado', async () => {
  const { drive, link, phone, clock } = await connected();
  clock.now += 15 * DAY;
  await link.ask();
  const refused = await box.seal(await box.pairingKey(phone.secret, 'refused'), 'refused', phone.id, '{"seq":2,"writtenAt":30}');
  await drive.write(phoneFile(phone.id), JSON.stringify({ version: 1, refused }));
  await link.poll();
  assert.deepEqual(await link.load(), { status: 'locked', refused: true });
});

test('uma mudança espera a resposta do celular', async () => {
  const { drive, link, phone } = await connected();
  drive.offline = true;
  await assert.rejects(link.propose({ entry: { id: 'a', password: 'primeira' } }));
  drive.offline = false;
  await link.poll(); // Envia o que tinha ficado para trás.
  assert.equal((await phone.readRequest('changes', phone.changesKey))[0].entry.password, 'primeira');

  await link.propose({ entry: { id: 'a', password: 'segunda' } });
  await link.propose({ delete: 'b' });
  const changes = await phone.readRequest('changes', phone.changesKey);
  // A segunda mudança da mesma senha substitui a primeira.
  assert.deepEqual(changes.map(({ seq, entry, delete: id }) => [seq, entry?.password ?? id]), [[3, 'segunda'], [4, 'b']]);
  assert.equal((await link.load()).entries[0].password, 'segredo');

  await phone.send([{ id: 'a', password: 'segunda' }], 20, [{ seq: 3, ok: true }, { seq: 4, ok: false }]);
  assert.deepEqual(await link.poll(), { refusedChanges: 1 });
  const { entries, changes: left } = await link.load();
  assert.equal(entries[0].password, 'segunda');
  assert.deepEqual(left, []);
});

test('recusa um cofre mais antigo ou alterado', async () => {
  const { drive, link, phone } = await connected();
  const old = drive.files.get(phoneFile(phone.id)).content;
  await phone.send([{ id: 'a', password: 'nova' }], 20);
  await link.poll();
  await drive.write(phoneFile(phone.id), old);
  await link.poll();
  assert.equal((await link.load()).entries[0].password, 'nova');

  const file = JSON.parse(old);
  file.vault = (file.vault[20] === 'A' ? 'B' : 'A') + file.vault.slice(1);
  await drive.write(phoneFile(phone.id), JSON.stringify(file));
  await assert.rejects(link.poll());
  assert.equal((await link.load()).entries[0].password, 'nova');
});

test('esquece tudo quando o celular desconecta', async () => {
  const { drive, link, phone } = await connected();
  await drive.delete({ name: phoneFile(phone.id) });
  assert.deepEqual(await link.poll(), { removed: true });
  assert.deepEqual(await link.load(), { status: 'none' });
});

test('desconectar pelo PC apaga os arquivos', async () => {
  const { drive, link } = await connected();
  await link.propose({ delete: 'a' });
  await link.disconnect();
  assert.equal(drive.files.size, 0);
  assert.deepEqual(await link.load(), { status: 'none' });
});
