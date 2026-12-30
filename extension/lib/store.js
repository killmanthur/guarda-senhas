// IndexedDB, porque o chrome.storage não guarda chaves do Web Crypto que não podem ser exportadas.
const open = () => new Promise((resolve, reject) => {
  const request = indexedDB.open('guarda-senhas', 1);
  request.onupgradeneeded = () => request.result.createObjectStore('state');
  request.onsuccess = () => resolve(request.result);
  request.onerror = () => reject(request.error);
});

async function run(mode, action) {
  const database = await open();
  try {
    return await new Promise((resolve, reject) => {
      const transaction = database.transaction('state', mode);
      const request = action(transaction.objectStore('state'));
      transaction.oncomplete = () => resolve(request.result);
      transaction.onabort = transaction.onerror = () => reject(transaction.error);
    });
  } finally {
    database.close();
  }
}

export const store = {
  get: () => run('readonly', (state) => state.get('link')),
  set: (link) => run('readwrite', (state) => state.put(link, 'link')),
  clear: () => run('readwrite', (state) => state.delete('link')),
};
