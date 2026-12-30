import { Link } from './lib/link.js';
import { store } from './lib/store.js';

// A confiança também vence com a extensão fechada: as chaves e o cofre saem deste PC em até uma hora.
const link = new Link(store, null);
const start = () => {
  chrome.alarms.create('expire', { periodInMinutes: 60 });
  link.expire();
};
chrome.runtime.onInstalled.addListener(start);
chrome.runtime.onStartup.addListener(start);
chrome.alarms.onAlarm.addListener(() => link.expire());
