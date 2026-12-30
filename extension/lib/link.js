import * as box from './crypto.js';

const VERSION = 1;
export const phoneFile = (id) => `pc-${id}-phone.json`;
export const pcFile = (id) => `pc-${id}-pc.json`;

/** Uma operação por vez, mesmo com o popup e uma aba abertos juntos. */
const oneAtATime = (action) => navigator.locks.request('link', action);

/**
 * A ligação deste Chrome com o celular. O estado, em `store`:
 * - `id`, `secret`: criados aqui e lidos pelo celular no QR code;
 * - `pending`: um pedido de abrir sem resposta, com o par de chaves e o número a mostrar;
 * - `session`: as chaves da última aprovação e até quando valem;
 * - `vault`, `changes`: o cofre recebido e as mudanças a aprovar, sempre cifrados com as chaves da sessão.
 */
export class Link {
  constructor(store, drive, { now = Date.now, lock = oneAtATime } = {}) {
    Object.assign(this, { store, drive, now, lock });
  }

  /** Começa do zero, com um QR code novo. */
  pair(name) {
    return this.lock(async () => {
      const old = await this.store.get();
      if (old) await this.#deleteFiles(old).catch(() => {}); // Sem internet, o celular percebe quando a confiança vencer.
      await this.store.set({
        id: box.hex(box.random(16)), secret: box.random(32), name, seq: 1, isNew: true, writtenAt: 0,
        pending: { pair: await box.newKeyPair(), number: box.randomNumber(), seq: 1 },
      });
    });
  }

  /** Pede para abrir de novo, quando os 15 dias acabam. */
  ask() {
    return this.lock(async () => {
      const state = await this.store.get();
      state.seq += 1;
      state.pending = { pair: await box.newKeyPair(), number: box.randomNumber(), seq: state.seq };
      state.refused = false;
      await this.#upload(state);
    });
  }

  /** Pede para criar ou mudar (`{ entry }`) ou apagar (`{ delete: id }`) uma senha. Só vale depois do OK no celular. */
  propose(change) {
    return this.lock(async () => {
      const state = await this.#current();
      if (!state?.session) throw new Error('O cofre está trancado');
      state.seq += 1;
      const target = (one) => one.entry?.id ?? one.delete;
      const others = (await this.#changes(state)).filter((one) => target(one) !== target(change));
      await this.#setChanges(state, [...others, { seq: state.seq, ...change }]);
      await this.#upload(state);
    });
  }

  /** Lê a resposta do celular. Devolve o que aconteceu de novo: `removed` ou `refusedChanges`. */
  poll() {
    return this.lock(async () => {
      const state = await this.#current();
      if (!state) return {};
      if (state.unsent) await this.#upload(state);
      const [file] = await this.drive.list([phoneFile(state.id)]);
      if (!file) {
        if (!state.session) return {};
        // Estava lá e sumiu: a pessoa desconectou este PC.
        await this.store.clear();
        return { removed: true };
      }
      if (file.modifiedTime === state.seen) return {};
      const news = await this.#receive(state, JSON.parse(await this.drive.read(file)));
      state.seen = file.modifiedTime;
      await this.store.set(state);
      return news;
    });
  }

  /** O que mostrar agora. `status`: none, pairing, asking, locked ou open. */
  load() {
    return this.lock(async () => {
      const state = await this.#current();
      if (!state) return { status: 'none' };
      if (state.session) {
        const { entries } = JSON.parse(await box.open(state.session.keys.vault, 'vault', state.id, state.vault));
        return { status: 'open', entries, changes: await this.#changes(state), expiresAt: state.session.expiresAt };
      }
      if (!state.pending) return { status: 'locked', refused: state.refused };
      const { number, pair } = state.pending;
      if (!state.isNew) return { status: 'asking', number };
      return { status: 'pairing', number, qr: box.qrText({ ...state, number, publicKey: pair.publicKey }) };
    });
  }

  /** Esquece o cofre se a confiança venceu. */
  expire() {
    return this.lock(() => this.#current());
  }

  disconnect() {
    return this.lock(async () => {
      const state = await this.store.get();
      await this.store.clear();
      if (state) await this.#deleteFiles(state);
    });
  }

  async #current() {
    const state = await this.store.get();
    if (state?.session && this.now() >= state.session.expiresAt) {
      state.session = state.vault = state.changes = null;
      await this.store.set(state);
    }
    return state;
  }

  async #receive(state, file) {
    if (file.version !== VERSION) throw new Error('Versão desconhecida');
    if (file.refused) {
      const key = await box.pairingKey(state.secret, 'refused');
      const { seq } = JSON.parse(await box.open(key, 'refused', state.id, file.refused));
      if (seq !== state.pending?.seq) return {};
      state.pending = null;
      state.refused = true;
      return {};
    }
    const keys = state.pending
      ? await box.sessionKeys(state.secret, state.pending.pair, box.decode(file.publicKey))
      : state.session?.keys;
    if (!keys) return {};
    let content;
    try {
      content = JSON.parse(await box.open(keys.vault, 'vault', state.id, file.vault));
    } catch (error) {
      if (state.pending) return {}; // Ainda é o arquivo da aprovação anterior.
      throw error;
    }
    // Quem mexesse no Drive poderia pôr de volta um arquivo antigo.
    if (content.writtenAt < state.writtenAt || this.now() >= content.expiresAt) return {};
    if (state.pending) state.changes = null;
    Object.assign(state, {
      session: { keys, expiresAt: content.expiresAt }, vault: file.vault, writtenAt: content.writtenAt,
      pending: null, isNew: false, refused: false,
    });
    const answers = new Map(content.answers.map(({ seq, ok }) => [seq, ok]));
    const changes = await this.#changes(state);
    await this.#setChanges(state, changes.filter(({ seq }) => !answers.has(seq)));
    return { refusedChanges: changes.filter(({ seq }) => answers.get(seq) === false).length };
  }

  async #changes(state) {
    return state.changes ? JSON.parse(await box.open(state.session.keys.changes, 'changes', state.id, state.changes)) : [];
  }

  async #setChanges(state, changes) {
    state.changes = changes.length ? await box.seal(state.session.keys.changes, 'changes', state.id, JSON.stringify(changes)) : null;
  }

  /** Guarda antes de enviar: sem internet, o próximo `poll` tenta de novo. */
  async #upload(state) {
    state.unsent = true;
    await this.store.set(state);
    const file = { version: VERSION };
    if (state.pending) {
      const { seq, number, pair } = state.pending;
      const content = JSON.stringify({ seq, number, name: state.name, publicKey: box.encode(pair.publicKey) });
      file.open = await box.seal(await box.pairingKey(state.secret, 'open'), 'open', state.id, content);
    }
    if (state.changes) file.changes = state.changes;
    await this.drive.write(pcFile(state.id), JSON.stringify(file));
    state.unsent = false;
    await this.store.set(state);
  }

  async #deleteFiles({ id }) {
    for (const file of await this.drive.list([phoneFile(id), pcFile(id)])) await this.drive.delete(file);
  }
}
