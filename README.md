<div align="center">

**Português** · [English](README.en.md) · [Español](README.es.md)

<img src="docs/icone.svg" width="112" alt="Ícone do Guarda Senhas: um cadeado com um campo de senha no corpo, sobre linhas de digital">

# Guarda Senhas

**Suas senhas em um cofre criptografado, que abre com a sua digital.**

![Android 12+](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7F52FF?logo=kotlin&logoColor=white)
[![Licença MIT](https://img.shields.io/badge/licen%C3%A7a-MIT-green)](LICENSE)

</div>

> [!WARNING]
> **Em desenvolvimento.** A sincronização com o Google Drive vem desativada. Sem ela, se você desinstalar o app, limpar os dados
> dele ou perder o celular, as senhas se perdem, **mesmo com a senha mestra ou as palavras de recuperação**. E ela é muito
> recente: não deixe aqui a única cópia de uma senha.

## O que já funciona

- Cofre criptografado no aparelho. A internet só é usada para ver se uma senha vazou e, se você ativar, para sincronizar.
- Sincronizar entre celulares e recuperar o cofre pela pasta escondida do seu Google Drive, com tudo cifrado antes de sair.
- Abrir com a digital. A chave fica no hardware seguro do celular e cada uso pede uma digital.
- Para quando a digital deixar de funcionar, você escolhe: uma senha mestra, 12 ou 24 palavras de recuperação (em português,
  inglês ou espanhol) ou as duas coisas.
- Criar, buscar, ver, editar e apagar senhas.
- Prints, gravação de tela e miniatura nos apps recentes bloqueados.
- Trancar sozinho após 2 minutos sem uso ou assim que a tela do celular apaga.
- Copiar a senha, com limpeza da área de transferência em cerca de 30 segundos.
- Preencher e guardar logins de outros apps e sites (Autofill), sempre com a digital, a senha mestra ou as palavras.
- Criar uma senha forte ao se cadastrar em um site ou app: ela é guardada e preenchida na hora.
- Avisar de senhas vazadas, repetidas ou fracas, com quantas vezes cada uma apareceu em vazamentos. Dá para ignorar
  as que não importam, como as de apps em teste, várias de uma vez.
- Abrir o site de uma senha direto no navegador.
- Importar o CSV de senhas do Chrome, e exportar no mesmo formato. Exportar pede a digital.
- Usar as senhas no Chrome do PC com a [extensão](#como-a-extensão-do-chrome-funciona), aprovada no celular.

Códigos 2FA ficam de fora de propósito: junto das senhas, deixariam de ser um segundo fator.

## Como o cofre funciona

```mermaid
flowchart LR
    D[Digital] --> K[Chave no Android Keystore]
    P[12 ou 24 palavras] --> H[HKDF-SHA256]
    S[Senha mestra] --> A[Argon2id]
    K -->|AES-GCM| M[Chave mestra]
    H -->|AES-GCM| M
    A -->|AES-GCM| M
    M -->|HKDF-SHA256| B[(Banco SQLCipher)]
```

- Uma **chave mestra** de 256 bits é sorteada na criação e nunca é guardada aberta. O aparelho guarda cópias cifradas
  dela: uma só a digital abre; as outras, só a senha mestra ou só as palavras.
- A senha mestra passa pelo Argon2id (64 MiB, 3 passadas), que torna lento e caro tentar adivinhá-la. Mesmo assim, a força
  dela depende de você: prefira uma frase longa. O mínimo é de 11 caracteres.
- As senhas ficam em um banco Room cifrado pelo [SQLCipher](https://www.zetetic.net/sqlcipher/), com uma chave derivada da mestra.
- As palavras seguem o [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki). Elas não ficam salvas em lugar nenhum.
- Se alguém cadastrar uma digital nova no celular, o Android destrói a chave da digital. O cofre passa a abrir só com a
  senha mestra ou as palavras, e aí você registra a digital de novo.
- **Sem a digital, a senha mestra e as palavras, não há como recuperar o cofre.**
- A criptografia vem de bibliotecas prontas: Tink, Bouncy Castle (Argon2id), SQLCipher e o próprio Android Keystore.

**Limites de hoje:** um celular com root ou com um app malicioso de acessibilidade pode ler o que aparece na tela. Em segundo
plano, o Android pode congelar o app: a senha copiada some com alguns segundos de atraso, e o cofre tranca assim que você volta.
Se o cofre trancar no meio de uma edição, o que você digitou fica na memória do app até você abrir de novo.

## Como o preenchimento funciona

- A sugestão que aparece no outro app diz só "Guarda Senhas". O cofre continua trancado até você usar a digital.
- **Sites:** a senha é oferecida no endereço salvo e nos subdomínios dele, só em páginas https e só em navegadores conhecidos.
  Qualquer app pode dizer que está mostrando o site do seu banco; nesse caso, aparece um aviso e nada é sugerido.
- **Apps:** na primeira vez você escolhe a senha. A escolha vale para aquele app com aquela assinatura: uma cópia falsa, com o
  mesmo nome, não recebe nada.
- No Chrome, ative também *Configurações → Serviços de preenchimento automático → Preencher com outro serviço*.
- Foi testado em emulador com apps de teste, ainda não no Chrome de verdade. Não há sugestões dentro do teclado.

O **CSV não tem proteção nenhuma**: quem abrir o arquivo vê todas as senhas. Depois de importar ou exportar, o app oferece apagá-lo.

## Como a sincronização funciona

- O app pede ao Google só a permissão `drive.appdata`: ele enxerga a própria pasta escondida e nenhum outro arquivo do seu Drive.
- Vai para o Drive o cofre cifrado com AES-GCM, com uma chave derivada da mestra, e as cópias da chave mestra que só a senha
  mestra ou as palavras abrem. O Google vê o tamanho dos arquivos e quando mudam, mas não o conteúdo.
- **Quem entrar na sua conta do Google pode copiar esses arquivos e tentar adivinhar a senha mestra** pelo tempo que quiser. O
  Argon2id atrapalha, mas o que protege mesmo é uma frase longa. As palavras de recuperação não dá para adivinhar.
- Trocar a senha mestra atualiza todos os arquivos do cofre no Drive, mas quem já tinha copiado um deles antes ainda pode
  tentar a senha antiga naquela cópia: a chave do cofre continua a mesma.
- Cada celular escreve só o próprio arquivo e lê os dos outros. Vale a versão mais nova de cada senha; se a mesma senha mudou em
  dois celulares, ficam as duas, uma com "(outra versão)" no nome.
- Sincroniza ao abrir o cofre e a cada mudança. Uma senha guardada pelo preenchimento automático vai na próxima vez que você
  abrir o app. A escolha de qual senha vale para cada app não é sincronizada.
- Apagar do Drive pede a digital e digitar "deletar". Os outros celulares notam, param de sincronizar e mantêm as senhas deles.
- Já funcionou em um celular com uma conta do Google de verdade; com dois celulares ao mesmo tempo, só foi testado com um Drive de
  mentira.

## Como a extensão do Chrome funciona

- O PC e o celular conversam por arquivos cifrados na mesma pasta escondida do Drive. Não há servidor nosso no meio, e por isso
  também não há notificação: para aprovar algo, você abre o app no celular.
- **Conectar:** o celular lê um QR code na tela do PC, você digita no celular o número de 3 dígitos que o PC mostra e usa a digital.
  O QR code leva um segredo que não passa pelo Drive: quem lê a pasta não consegue se passar pelo PC nem pelo celular.
- **A chave mestra não vai para o PC.** Ele recebe uma cópia do cofre cifrada só para ele, com chaves combinadas por ECDH (P-256),
  HKDF-SHA256 e AES-GCM: Tink no celular e Web Crypto na extensão.
- O PC é confiável por **15 dias**. Depois, a extensão apaga as chaves e a cópia, o celular apaga o arquivo do Drive, e abrir de novo
  pede o número e a digital. Dá para desconectar antes, pelos dois lados.
- **Criar, mudar ou apagar** uma senha no PC só vale depois do seu OK no celular.
- **Preencher** acontece quando você clica: a extensão não fica lendo as páginas. A senha é oferecida no endereço salvo e nos
  subdomínios dele, só em https ou em um site rodando no próprio PC.

**Limites:** durante os 15 dias, quem usar o seu perfil do Chrome, ou um programa malicioso no PC, consegue ver as senhas, e o que já
foi visto não dá para desver: ao desconectar um PC em que você não confia mais, troque as senhas. O acesso ao Google dado ao Chrome
também alcança o cofre cifrado do Drive, como descrito acima. A senha copiada na extensão não some sozinha. A extensão não preenche
logins dentro de quadros de outros sites (iframes) e ainda não oferece guardar uma senha digitada em uma página.

## Como sabemos que uma senha vazou

- O app usa o [Have I Been Pwned](https://haveibeenpwned.com/Passwords), que reúne senhas expostas em invasões de sites. Ele
  calcula o SHA-1 da senha e envia **só os 5 primeiros dos 40 caracteres**. O serviço devolve todos os códigos que começam igual, e
  a comparação é feita no celular. A senha, o site e o usuário não saem do aparelho. O serviço vê o seu IP, como qualquer site.
- O número conta todo mundo que usou a senha: não quer dizer que a sua conta foi invadida.
- Com o cofre aberto, confere as senhas novas e as que não são conferidas há uma semana. No preenchimento automático, confere a do
  site, esperando no máximo 2 segundos, e as que faltarem em segundo plano. Nesse caso o cofre só fecha quando a checagem acaba.
- Senhas repetidas e fracas são achadas no próprio aparelho, sem internet. A força é medida pelo
  [zxcvbn](https://github.com/nulab/zxcvbn4j), que conhece palavras comuns sobretudo em inglês: uma senha fraca em português pode passar.

## Compilar

Precisa do JDK 17 ou mais novo e do Android SDK.

```bash
./gradlew assembleDebug                # APK em app/build/outputs/apk/debug
./gradlew testDebugUnitTest            # testes no computador
./gradlew connectedDebugAndroidTest    # testes do banco, em um celular ou emulador
```

Para a sincronização funcionar no seu próprio APK, o Google precisa conhecê-lo. No [Google Cloud](https://console.cloud.google.com),
crie um projeto, ative a *Google Drive API*, configure a tela de consentimento com o escopo `drive.appdata` e crie um ID de cliente
OAuth do tipo Android, com o pacote `br.app.guardasenhas` e o SHA-1 da sua chave (`./gradlew signingReport`). Nada disso entra no
código. Para usar uma chave de assinatura sua, salve-a como `app/debug.keystore`; o git a ignora.

### Extensão do Chrome

É JavaScript puro, em [`extension`](extension), sem etapa de compilação. Os testes rodam com `node --test`, dentro da pasta.

1. No mesmo projeto do Google Cloud, crie um ID de cliente OAuth do tipo **Extensão do Chrome**, com o ID do item
   `hhcgikoeboneofgbaenllkaephgfjpnk`.
2. Em uma cópia da pasta, ponha esse ID de cliente no `client_id` do `manifest.json`.
3. Em `chrome://extensions`, ative o *Modo do desenvolvedor* e use *Carregar sem compactação* para escolher a pasta.

Achou um problema? Abra uma issue. Se for uma falha de segurança, use a aba **Security** do repositório para avisar em particular.

## Licença

O código é [MIT](LICENSE). Os componentes de terceiros mantêm as deles:

| Componente | Licença |
|---|---|
| [SQLCipher](https://github.com/sqlcipher/sqlcipher-android), da Zetetic | BSD de 3 cláusulas |
| [Tink](https://github.com/tink-crypto/tink-java), do Google | Apache 2.0 |
| [Bouncy Castle](https://www.bouncycastle.org) | MIT |
| [Listas de palavras do BIP-39](https://github.com/bitcoin/bips/tree/master/bip-0039) (`assets/bip39`) | MIT |
| [zxcvbn4j](https://github.com/nulab/zxcvbn4j), da Nulab | MIT |
| [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded), da JourneyApps, e [ZXing](https://github.com/zxing/zxing) | Apache 2.0 |
| [qrcode-generator](https://github.com/kazuhikoarase/qrcode-generator), de Kazuhiko Arase (`extension/lib/qrcode.mjs`) | MIT |
| Google Play Services (só para autorizar o Drive) | [Termos do Android SDK](https://developer.android.com/studio/terms) |
| [Ícones Tabler](https://github.com/tabler/tabler-icons) | MIT |
