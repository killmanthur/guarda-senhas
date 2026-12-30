import assert from 'node:assert/strict';
import { test } from 'node:test';
import { canFill, hostOf, sameSite } from '../lib/site.js';

test('uma senha vale no endereço salvo e nos subdomínios dele', () => {
  assert.ok(sameSite('exemplo.com', 'https://www.exemplo.com/entrar'));
  assert.ok(sameSite('https://exemplo.com/a?b=c', 'https://conta.exemplo.com'));
  assert.ok(!sameSite('conta.exemplo.com', 'https://exemplo.com'));
  assert.ok(!sameSite('exemplo.com', 'https://exemplo.com.golpe.net'));
  assert.ok(!sameSite('exemplo.com', 'https://meuexemplo.com'));
  assert.ok(!sameSite('com', 'https://exemplo.com'));
  assert.ok(!sameSite('android://abc@com.exemplo/', 'https://com.exemplo'));
  assert.ok(!sameSite('', 'https://exemplo.com'));
  assert.equal(hostOf('não é um site'), null);
});

test('só preenche em https ou neste PC', () => {
  assert.ok(canFill('https://exemplo.com'));
  assert.ok(canFill('http://localhost:3000/login'));
  assert.ok(!canFill('http://exemplo.com'));
  assert.ok(!canFill('chrome://settings'));
  assert.ok(!canFill(undefined));
});
