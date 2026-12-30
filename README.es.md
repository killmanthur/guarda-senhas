<div align="center">

[Português](README.md) · [English](README.en.md) · **Español**

<img src="docs/icone.svg" width="112" alt="Ícono de Guarda Senhas: un candado con un campo de contraseña en el cuerpo, sobre líneas de huella">

# Guarda Senhas

**Tus contraseñas en una bóveda cifrada que se abre con tu huella.**

</div>

> [!WARNING]
> **En desarrollo.** La sincronización con Google Drive viene desactivada. Sin ella, si desinstalas la app, borras sus datos o
> pierdes el teléfono, las contraseñas se pierden, **incluso con la contraseña maestra o las palabras de recuperación**. Y es
> muy reciente: no dejes aquí la única copia de una contraseña.

## Lo que ya funciona

- Bóveda cifrada en el dispositivo. Internet solo se usa para ver si una contraseña se filtró y, si lo activas, para sincronizar.
- Sincronizar entre teléfonos y recuperar la bóveda con la carpeta oculta de tu Google Drive, todo cifrado antes de salir.
- Abrir con la huella. La clave vive en el hardware seguro del teléfono y cada uso pide una huella.
- Para cuando la huella deje de funcionar, tú eliges: una contraseña maestra, 12 o 24 palabras de recuperación (en portugués,
  inglés o español) o ambas.
- Crear, buscar, ver, editar y eliminar contraseñas.
- Capturas, grabación de pantalla y miniatura en apps recientes bloqueadas.
- Se bloquea sola tras 2 minutos sin uso o en cuanto se apaga la pantalla del teléfono.
- Copiar la contraseña, con limpieza del portapapeles en unos 30 segundos.
- Completar y guardar inicios de sesión de otras apps y sitios (Autofill), siempre con la huella, la contraseña maestra o las palabras.
- Crear una contraseña segura al registrarte en un sitio o app: se guarda y se completa al momento.
- Avisar de contraseñas filtradas, repetidas o débiles, con cuántas veces apareció cada una en filtraciones.
  Puedes ignorar las que no importan, como las de apps en prueba, varias a la vez.
- Abrir el sitio de una contraseña directo en el navegador.
- Importar el CSV de contraseñas de Chrome y exportar en el mismo formato. Exportar pide la huella.
- Usar tus contraseñas en Chrome en el PC con la [extensión](#cómo-funciona-la-extensión-de-chrome), aprobada en el teléfono.

Los códigos 2FA quedan fuera a propósito: junto a las contraseñas dejarían de ser un segundo factor.

## Cómo funciona la bóveda

- Una **clave maestra** aleatoria de 256 bits nunca se guarda en claro. El dispositivo guarda copias cifradas (AES-GCM): una que
  solo abre la huella, con Android Keystore, y otras que solo abren la contraseña maestra (Argon2id) o las palabras (HKDF-SHA256).
- Argon2id (64 MiB, 3 pasadas) hace lento y caro adivinar la contraseña maestra, pero su fuerza depende de ti: prefiere una
  frase larga. El mínimo es de 11 caracteres.
- Las contraseñas están en una base Room cifrada por [SQLCipher](https://www.zetetic.net/sqlcipher/), con una clave derivada de la maestra.
- Las palabras siguen el [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki) y no se guardan en ningún lugar.
- Si alguien registra una huella nueva en el teléfono, Android destruye la clave de la huella. La bóveda solo se abre con la
  contraseña maestra o las palabras, y entonces puedes registrar la huella de nuevo.
- **Sin la huella, la contraseña maestra y las palabras, no hay forma de recuperar la bóveda.**
- La criptografía viene de bibliotecas existentes: Tink, Bouncy Castle (Argon2id), SQLCipher y el propio Android Keystore.

**Límites actuales:** un teléfono con root o una app maliciosa de accesibilidad puede leer lo que aparece en pantalla. En segundo
plano, Android puede congelar la app: la contraseña copiada desaparece con unos segundos de retraso y la bóveda se bloquea en
cuanto vuelves. Si se bloquea en medio de una edición, lo que escribiste queda en la memoria de la app hasta que la abras de nuevo.

## Cómo funciona el autocompletado

- La sugerencia que aparece en la otra app solo dice "Guarda Senhas". La bóveda sigue bloqueada hasta que usas la huella.
- **Sitios:** la contraseña se ofrece en la dirección guardada y sus subdominios, solo en páginas https y solo en navegadores
  conocidos. Cualquier app puede decir que muestra el sitio de tu banco; en ese caso aparece un aviso y no se sugiere nada.
- **Apps:** la primera vez eliges la contraseña. La elección queda ligada a esa app y a su firma: una copia falsa con el mismo
  nombre no recibe nada.
- En Chrome, activa también *Configuración → Servicios de autocompletar → Autocompletar con otro servicio*.
- Se probó en un emulador con apps de prueba, todavía no en Chrome real. No hay sugerencias dentro del teclado.

El **CSV no tiene ninguna protección**: quien abra el archivo ve todas las contraseñas. Después de importar o exportar, la app ofrece borrarlo.

## Cómo funciona la sincronización

- La app solo pide a Google el permiso `drive.appdata`: ve su propia carpeta oculta y ningún otro archivo de tu Drive.
- Al Drive va la bóveda cifrada con AES-GCM, con una clave derivada de la maestra, y las copias de la clave maestra que solo abren la
  contraseña maestra o las palabras. Google ve el tamaño de los archivos y cuándo cambian, no el contenido.
- **Quien entre en tu cuenta de Google puede copiar esos archivos e intentar adivinar la contraseña maestra** todo el tiempo que
  quiera. Argon2id lo frena, pero lo que protege de verdad es una frase larga. Las palabras de recuperación no se pueden adivinar.
- Cambiar la contraseña maestra actualiza todos los archivos de la bóveda en Drive, pero quien ya había copiado uno aún puede
  probar la anterior en esa copia: la clave de la bóveda sigue siendo la misma.
- Cada teléfono escribe solo su propio archivo y lee los de los demás. Vale la versión más nueva de cada contraseña; si la misma
  cambió en dos teléfonos, quedan las dos, una con "(otra versión)" en el nombre.
- Sincroniza al abrir la bóveda y con cada cambio. Una contraseña guardada con el autocompletado va la próxima vez que abras la app.
  La elección de qué contraseña usa cada app no se sincroniza.
- Borrar del Drive pide la huella y escribir "eliminar". Los demás teléfonos lo notan, dejan de sincronizar y conservan las suyas.
- Ya funcionó en un teléfono con una cuenta real de Google; con dos teléfonos a la vez solo se probó con un Drive simulado.

## Cómo funciona la extensión de Chrome

- El PC y el teléfono intercambian archivos cifrados en la misma carpeta oculta de Drive. No hay ningún servidor nuestro, y por eso
  tampoco hay notificaciones: para aprobar algo, abres la app en el teléfono.
- **Conectar:** el teléfono lee un código QR en el PC, escribes en el teléfono el número de 3 dígitos que muestra el PC y usas la
  huella. El código QR lleva un secreto que nunca pasa por Drive.
- **La clave maestra no llega al PC.** Recibe una copia de la bóveda cifrada solo para él, con claves acordadas por ECDH (P-256),
  HKDF-SHA256 y AES-GCM: Tink en el teléfono y Web Crypto en la extensión.
- El PC es confiable durante **15 días**. Después, la extensión borra las claves y la copia, y abrir de nuevo pide el número y la
  huella. Puedes desconectarlo antes desde cualquiera de los dos lados.
- **Crear, cambiar o eliminar** una contraseña en el PC solo tiene efecto con tu OK en el teléfono.
- **Rellenar** ocurre cuando haces clic: la extensión no lee las páginas por su cuenta. Solo en https o en un sitio que corre en el PC.

**Límites:** durante los 15 días, quien use tu perfil de Chrome, o un programa malicioso en el PC, puede ver las contraseñas. Si
desconectas un PC en el que ya no confías, cámbialas. El acceso a Google dado a Chrome también alcanza la bóveda cifrada de Drive. La
contraseña copiada en la extensión no se borra sola. No rellena formularios dentro de marcos de otros sitios y todavía no ofrece
guardar una contraseña escrita en una página.

## Cómo sabemos que una contraseña se filtró

- La app usa [Have I Been Pwned](https://haveibeenpwned.com/Passwords), que reúne contraseñas expuestas cuando se hackearon sitios.
  Calcula el SHA-1 de la contraseña y envía **solo los 5 primeros de sus 40 caracteres**. El servicio devuelve todos los códigos que
  empiezan igual, y la comparación se hace en el teléfono. La contraseña, el sitio y el usuario no salen de él. El servicio ve tu
  IP, como cualquier sitio.
- El número cuenta a todos los que usaron la contraseña: no significa que hayan entrado en tu cuenta.
- Con la bóveda abierta, revisa las nuevas y las que llevan una semana sin revisar. En el autocompletado, revisa la del sitio,
  esperando 2 segundos como máximo, y las que falten en segundo plano. En ese caso la bóveda solo se cierra al terminar.
- Las repetidas y las débiles se encuentran en el dispositivo, sin internet. La fuerza la mide
  [zxcvbn](https://github.com/nulab/zxcvbn4j), que conoce sobre todo palabras comunes en inglés: una débil en español puede pasar.

## Compilar

Necesitas JDK 17 o posterior y el Android SDK.

```bash
./gradlew assembleDebug                # APK en app/build/outputs/apk/debug
./gradlew testDebugUnitTest            # pruebas en la computadora
./gradlew connectedDebugAndroidTest    # pruebas de la base, en un teléfono o emulador
```

Para que la sincronización funcione en tu propio APK, Google tiene que conocerlo. En [Google Cloud](https://console.cloud.google.com),
crea un proyecto, activa la *Google Drive API*, configura la pantalla de consentimiento con el alcance `drive.appdata` y crea un ID de
cliente OAuth de tipo Android, con el paquete `br.app.guardasenhas` y el SHA-1 de tu clave (`./gradlew signingReport`). Nada de eso va
en el código. Para usar tu propia clave de firma, guárdala como `app/debug.keystore`; git la ignora.

¿Encontraste un problema? Abre una issue. Si es una falla de seguridad, usa la pestaña **Security** del repositorio para avisar en privado.

## Licencia

[MIT](LICENSE). Los componentes de terceros mantienen las suyas: Google Play Services (términos del Android SDK, solo para autorizar Drive), SQLCipher (BSD de 3 cláusulas), Tink (Apache 2.0), Bouncy Castle (MIT), listas BIP-39 (MIT), [zxcvbn4j](https://github.com/nulab/zxcvbn4j) (MIT), [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded) (Apache 2.0), [qrcode-generator](https://github.com/kazuhikoarase/qrcode-generator) (MIT), [iconos Tabler](https://github.com/tabler/tabler-icons) (MIT).
