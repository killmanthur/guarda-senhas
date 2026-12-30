// O acesso à conta do Google é do próprio Chrome: a extensão nunca vê a senha dela.
export class NeedsSignIn extends Error {}

export const google = {
  async token(interactive = false) {
    try {
      const { token } = await chrome.identity.getAuthToken({ interactive });
      if (token) return token;
    } catch (error) {
      // Com a janela do Google aberta, o motivo interessa: a pessoa pode ter fechado ou o cadastro pode estar errado.
      if (interactive) throw error;
    }
    throw new NeedsSignIn();
  },
  forget: (token) => chrome.identity.removeCachedAuthToken({ token }),
};
