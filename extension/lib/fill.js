/**
 * Roda dentro da página, então não pode usar nada de fora. Preenche só se a página ainda for `origin`.
 * Devolve `moved`, `none` ou `ok`.
 */
export function fillPage(origin, username, password) {
  if (location.origin !== origin) return 'moved';
  const inputs = [...document.querySelectorAll('input')]
    .filter((input) => input.getClientRects().length > 0 && !input.disabled && !input.readOnly);
  const put = (input, value) => {
    input.focus();
    // Pelo setter original: o React e outros trocam o do campo e ignorariam a mudança.
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set.call(input, value);
    input.dispatchEvent(new Event('input', { bubbles: true }));
    input.dispatchEvent(new Event('change', { bubbles: true }));
  };
  const isText = (input) => ['text', 'email', 'tel'].includes(input.type);
  const secret = inputs.find((input) => input.type === 'password' && input.autocomplete === 'current-password') ??
    inputs.find((input) => input.type === 'password' && input.autocomplete !== 'new-password');
  const looksLikeUser = (input) => isText(input) &&
    (/username|email/.test(input.autocomplete) || input.type === 'email' || /user|login|e-?mail|cpf|usu[aá]rio/i.test(`${input.name} ${input.id}`));
  // O usuário costuma ser o campo logo antes da senha. Em logins de duas telas, ele vem sozinho.
  const before = secret ? inputs.slice(0, inputs.indexOf(secret)).filter(isText) : [];
  const user = before.findLast(looksLikeUser) ?? before.at(-1) ?? (secret ? undefined : inputs.find(looksLikeUser));
  if (!user && !secret) return 'none';
  if (user && username) put(user, username);
  if (secret) put(secret, password);
  return 'ok';
}
