<div align="center">

[Português](README.md) · [English](README.en.md) · **Español**

<img src="docs/icone.svg" width="112" alt="Ícono de Guarda Senhas: un candado con un campo de contraseña en el cuerpo, sobre líneas de huella">

# Guarda Senhas

**Tus contraseñas en una bóveda cifrada que se abre con tu huella.**

</div>

> [!WARNING]
> **En desarrollo.** Aún no hay sincronización: si desinstalas la app, borras sus datos o pierdes el teléfono, las contraseñas
> se pierden, **incluso con la contraseña maestra o las palabras de recuperación**. No dejes aquí la única copia de una contraseña.

## Lo que ya funciona

- Bóveda cifrada en el dispositivo, sin acceso a internet (la app ni siquiera pide el permiso).
- Abrir con la huella. La clave vive en el hardware seguro del teléfono y cada uso pide una huella.
- Para cuando la huella deje de funcionar, tú eliges: una contraseña maestra, 12 o 24 palabras de recuperación (en portugués,
  inglés o español) o ambas.
- Crear, buscar, ver, editar y eliminar contraseñas.
- Capturas, grabación de pantalla y miniatura en apps recientes bloqueadas.
- Se bloquea sola tras 2 minutos sin uso o en cuanto se apaga la pantalla del teléfono.
- Copiar la contraseña, con limpieza del portapapeles en unos 30 segundos.
- Completar y guardar inicios de sesión de otras apps y sitios (Autofill), siempre con la huella, la contraseña maestra o las palabras.
- Importar el CSV de contraseñas de Chrome y exportar en el mismo formato. Exportar pide la huella.

## Próximos pasos

- [ ] Sincronización cifrada en la carpeta oculta de Google Drive
- [ ] Alerta de contraseñas filtradas, débiles o repetidas, con Have I Been Pwned
- [ ] Extensión de Chrome vinculada por código QR y aprobada en el teléfono

Los códigos 2FA quedan fuera a propósito: junto a las contraseñas dejarían de ser un segundo factor.

## Cómo funciona la bóveda

- Una **clave maestra** aleatoria de 256 bits nunca se guarda en claro. El dispositivo guarda copias cifradas (AES-GCM): una que
  solo abre la huella, con Android Keystore, y otras que solo abren la contraseña maestra (Argon2id) o las palabras (HKDF-SHA256).
- Argon2id (64 MiB, 3 pasadas) hace lento y caro adivinar la contraseña maestra, pero su fuerza depende de ti: prefiere una
  frase larga. El mínimo es de 12 caracteres.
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

## Compilar

Necesitas JDK 17 o posterior y el Android SDK.

```bash
./gradlew assembleDebug                # APK en app/build/outputs/apk/debug
./gradlew testDebugUnitTest            # pruebas en la computadora
./gradlew connectedDebugAndroidTest    # pruebas de la base, en un teléfono o emulador
```

¿Encontraste un problema? Abre una issue. Si es una falla de seguridad, usa la pestaña **Security** del repositorio para avisar en privado.

## Licencia

[MIT](LICENSE). Los componentes de terceros mantienen las suyas: SQLCipher (BSD de 3 cláusulas), Tink (Apache 2.0), Bouncy Castle (MIT), listas BIP-39 (MIT), [iconos Tabler](https://github.com/tabler/tabler-icons) (MIT).
