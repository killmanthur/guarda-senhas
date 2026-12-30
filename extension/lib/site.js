// As mesmas regras do SiteMatch.kt, no app.

export const withScheme = (site) => (!site || site.includes('://') ? site : `https://${site}`);

export function hostOf(site) {
  try {
    const { protocol, hostname } = new URL(withScheme(site.trim()));
    if (protocol !== 'https:' && protocol !== 'http:') return null;
    return hostname.replace(/\.$/, '').replace(/^www\./, '') || null;
  } catch {
    return null;
  }
}

const isLocal = (host) => host === 'localhost' || host === '127.0.0.1' || host.endsWith('.localhost');

/** Onde dá para preencher: https, ou um site rodando neste PC. Em http, qualquer um na rede poderia trocar a página. */
export function canFill(address) {
  if (!/^https?:/.test(address ?? '')) return false;
  return address.startsWith('https:') || isLocal(new URL(address).hostname);
}

/** O endereço salvo ou um subdomínio dele, nunca o contrário: exemplo.com pode ser de outra pessoa que conta.exemplo.com. */
export function sameSite(saved, address) {
  const wanted = hostOf(saved);
  const host = hostOf(address);
  if (!wanted || !host) return false;
  if (host === wanted) return true;
  // Um subdomínio de "com" ou de um número de IP não quer dizer nada.
  return wanted.includes('.') && !/^[\d.]+$|^\[/.test(wanted) && host.endsWith(`.${wanted}`);
}
