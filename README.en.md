<div align="center">

[Português](README.md) · **English** · [Español](README.es.md)

<img src="docs/icone.svg" width="112" alt="Guarda Senhas icon: a padlock with a password field on its body, over fingerprint lines">

# Guarda Senhas

**Your passwords in an encrypted vault that opens with your fingerprint.**

</div>

> [!WARNING]
> **Work in progress.** There is no export or sync yet: if you uninstall the app, clear its data or lose the phone, the
> passwords are gone, **even if you have the master password or the recovery words**. Don't keep the only copy of a password in it.

## What works today

- Encrypted on-device vault, with no internet access (the app doesn't even request the permission).
- Fingerprint unlock. The key lives in the phone's secure hardware, and every use needs a fingerprint.
- For when the fingerprint stops working, you choose: a master password, 12 or 24 recovery words (in Portuguese, English or
  Spanish), or both.
- Create, search, view, edit and delete passwords.
- Screenshots, screen recording and the recent-apps thumbnail are blocked.

## Next steps

- [ ] Autofill, and Chrome CSV import/export
- [ ] Auto-lock when idle, and copy with the clipboard cleared after 30 s
- [ ] Encrypted sync in Google Drive's hidden app folder
- [ ] Leaked, weak and reused password alerts, with Have I Been Pwned
- [ ] Chrome extension paired by QR code and approved on the phone

2FA codes are left out on purpose: stored next to the passwords, they would no longer be a second factor.

## How the vault works

- A random 256-bit **master key** is never stored in the clear. The device keeps encrypted (AES-GCM) copies: one that only the
  fingerprint opens, through Android Keystore, and others that only the master password (Argon2id) or the words (HKDF-SHA256) open.
- Argon2id (64 MiB, 3 passes) makes guessing the master password slow and expensive, but its strength still depends on you:
  prefer a long phrase. The minimum is 12 characters.
- Passwords live in a Room database encrypted by [SQLCipher](https://www.zetetic.net/sqlcipher/), with a key derived from the master key.
- The words follow [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki) and are not saved anywhere.
- If someone adds a new fingerprint to the phone, Android destroys the fingerprint key. Only the master password or the
  words open the vault then, and you can register the fingerprint again.
- **Without the fingerprint, the master password and the words, the vault cannot be recovered.**
- The cryptography comes from existing libraries: Tink, Bouncy Castle (Argon2id), SQLCipher and Android Keystore itself.

**Current limits:** once open, the vault only locks with the padlock button or when Android ends the app. A rooted phone or a
malicious accessibility app can read what is on screen.

## Build

You need JDK 17 or newer and the Android SDK.

```bash
./gradlew assembleDebug                # APK in app/build/outputs/apk/debug
./gradlew testDebugUnitTest            # tests on the computer
./gradlew connectedDebugAndroidTest    # database tests, on a phone or emulator
```

Found a problem? Open an issue. For a security flaw, use the repository's **Security** tab to report it privately.

## License

[MIT](LICENSE). Third-party components keep their own: SQLCipher (3-clause BSD), Tink (Apache 2.0), Bouncy Castle (MIT), BIP-39 word lists (MIT).
