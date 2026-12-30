// As mesmas contas do PcCrypto.kt, no app, com o Web Crypto. Mudar um rótulo aqui exige mudar lá.
const LABEL = 'guarda-senhas/pc/v1';
const CURVE = { name: 'ECDH', namedCurve: 'P-256' };
const IV_SIZE = 12;

const utf8 = (text) => new TextEncoder().encode(text);
export const encode = (bytes) => btoa(Array.from(bytes, (byte) => String.fromCharCode(byte)).join(''));
export const decode = (text) => Uint8Array.from(atob(text), (char) => char.charCodeAt(0));
export const hex = (bytes) => Array.from(bytes, (byte) => byte.toString(16).padStart(2, '0')).join('');
export const random = (size) => crypto.getRandomValues(new Uint8Array(size));

/** Três dígitos, todos com a mesma chance. */
export function randomNumber() {
  for (;;) {
    const value = crypto.getRandomValues(new Uint16Array(1))[0];
    if (value < 65000) return String(value % 1000).padStart(3, '0');
  }
}

/** A chave privada não pode ser exportada, nem por esta extensão. */
export async function newKeyPair() {
  const pair = await crypto.subtle.generateKey(CURVE, false, ['deriveBits']);
  return { privateKey: pair.privateKey, publicKey: new Uint8Array(await crypto.subtle.exportKey('raw', pair.publicKey)) };
}

async function derive(input, salt, info) {
  const key = await crypto.subtle.importKey('raw', input, 'HKDF', false, ['deriveKey']);
  const params = { name: 'HKDF', hash: 'SHA-256', salt, info: utf8(info) };
  return crypto.subtle.deriveKey(params, key, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
}

/** Para o que é trocado fora de uma sessão: `open` e `refused`. */
export const pairingKey = (secret, use) => derive(secret, new Uint8Array(0), `${LABEL}/${use}`);

/** As chaves de uma aprovação. O celular chega às mesmas com a chave privada dele. */
export async function sessionKeys(secret, pair, phonePublicKey) {
  const theirs = await crypto.subtle.importKey('raw', phonePublicKey, CURVE, false, []);
  const shared = new Uint8Array(await crypto.subtle.deriveBits({ name: 'ECDH', public: theirs }, pair.privateKey, 256));
  const key = (use) => derive(shared, secret, `${LABEL}/${use}|${encode(pair.publicKey)}|${encode(phonePublicKey)}`);
  const keys = { vault: await key('vault'), changes: await key('changes') };
  shared.fill(0);
  return keys;
}

const params = (iv, use, pcId) => ({ name: 'AES-GCM', iv, additionalData: utf8(`${LABEL}/${use}|${pcId}`) });

export async function seal(key, use, pcId, text) {
  const iv = random(IV_SIZE);
  const sealed = new Uint8Array(await crypto.subtle.encrypt(params(iv, use, pcId), key, utf8(text)));
  const all = new Uint8Array(IV_SIZE + sealed.length);
  all.set(iv);
  all.set(sealed, IV_SIZE);
  return encode(all);
}

/** Falha se o texto foi alterado ou é de outro PC. */
export async function open(key, use, pcId, sealed) {
  const all = decode(sealed);
  const text = await crypto.subtle.decrypt(params(all.slice(0, IV_SIZE), use, pcId), key, all.slice(IV_SIZE));
  return new TextDecoder().decode(text);
}

/** O texto do QR code. O PcCode, no app, lê os campos nesta ordem. */
export function qrText({ id, secret, publicKey, number, name }) {
  const idBytes = id.match(/../g).map((byte) => parseInt(byte, 16));
  const bytes = [...idBytes, ...secret, ...publicKey, ...utf8(number), ...utf8(name)];
  return 'GS1.' + encode(bytes).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
}
