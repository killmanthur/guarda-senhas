// A pasta escondida do app no Google Drive. O Google deixa o app do celular e a extensão dividirem a mesma pasta.
const SERVER = 'https://www.googleapis.com';

export class DriveError extends Error {
  constructor(status) {
    super(`Drive respondeu ${status}`);
    this.status = status;
  }
}

export class Drive {
  /** `auth.token()` dá o acesso atual; `auth.forget(token)`, chamado se ele venceu, faz o próximo ser outro. */
  constructor(auth, server = SERVER) {
    this.auth = auth;
    this.server = server;
  }

  /** Só os arquivos com estes nomes. */
  async list(names) {
    const query = new URLSearchParams({
      spaces: 'appDataFolder', pageSize: '100', fields: 'files(id,name,modifiedTime)',
      q: names.map((name) => `name = '${name}'`).join(' or '),
    });
    const { files } = await (await this.#call('GET', `/drive/v3/files?${query}`)).json();
    return files.filter((file) => names.includes(file.name));
  }

  async read(file) {
    return (await this.#call('GET', `/drive/v3/files/${file.id}?alt=media`)).text();
  }

  /** Cria, ou grava por cima se já existe. */
  async write(name, content) {
    const [file, ...extra] = await this.list([name]);
    if (file) {
      await this.#call('PATCH', `/upload/drive/v3/files/${file.id}?uploadType=media`, content, 'application/json');
      for (const other of extra) await this.delete(other);
      return;
    }
    const boundary = 'guarda-senhas';
    const metadata = JSON.stringify({ name, parents: ['appDataFolder'] });
    const body = `--${boundary}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${metadata}\r\n` +
      `--${boundary}\r\nContent-Type: application/json\r\n\r\n${content}\r\n--${boundary}--`;
    await this.#call('POST', '/upload/drive/v3/files?uploadType=multipart', body, `multipart/related; boundary=${boundary}`);
  }

  async delete(file) {
    try {
      await this.#call('DELETE', `/drive/v3/files/${file.id}`);
    } catch (error) {
      if (error.status !== 404) throw error; // O celular apagou antes.
    }
  }

  async #call(method, path, body, type, isRetry = false) {
    const token = await this.auth.token();
    const headers = { Authorization: `Bearer ${token}` };
    if (type) headers['Content-Type'] = type;
    const response = await fetch(this.server + path, { method, headers, body, cache: 'no-store' });
    if (response.status === 401 && !isRetry) {
      await this.auth.forget(token);
      return this.#call(method, path, body, type, true);
    }
    if (!response.ok) throw new DriveError(response.status);
    return response;
  }
}
