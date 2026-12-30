<div align="center">

[Português](README.md) · **English** · [Español](README.es.md)

<img src="docs/icone.svg" width="112" alt="Guarda Senhas icon: a padlock with a password field on its body, over fingerprint lines">

# Guarda Senhas

**Your passwords in an encrypted vault that opens with your fingerprint.**

</div>

> [!WARNING]
> **Work in progress.** Google Drive sync is off by default. Without it, if you uninstall the app, clear its data or lose your
> phone, the passwords are gone, **even with the master password or the recovery words**. And it is very
> new: do not keep the only copy of a password in it.

## What works today

- Encrypted on-device vault. The internet is only used to see whether a password leaked and, if you turn it on, to sync.
- Sync between phones and restore the vault through a hidden folder of your Google Drive, encrypted before it leaves the phone.
- Fingerprint unlock. The key lives in the phone's secure hardware, and every use needs a fingerprint.
- For when the fingerprint stops working, you choose: a master password, 12 or 24 recovery words (in Portuguese, English or
  Spanish), or both.
- Create, search, view, edit and delete passwords.
- Screenshots, screen recording and the recent-apps thumbnail are blocked.
- Locks itself after 2 minutes without use, or as soon as the phone's screen turns off.
- Copy a password, with the clipboard cleared in about 30 seconds.
- Fill and save logins from other apps and sites (Autofill), always with your fingerprint, master password or words.
- Create a strong password when you sign up on a site or app: it is saved and filled in right away.
- Warnings about leaked, repeated or weak passwords, with how many times each one was found in leaks. You can ignore
  the ones that do not matter, such as test apps, several at once.
- Open a password's site straight in the browser.
- Import Chrome's password CSV, and export in the same format. Exporting asks for your fingerprint.
- Use your passwords in Chrome on a PC with the [extension](#how-the-chrome-extension-works), approved on the phone.

2FA codes are left out on purpose: stored next to the passwords, they would no longer be a second factor.

## How the vault works

- A random 256-bit **master key** is never stored in the clear. The device keeps encrypted (AES-GCM) copies: one that only the
  fingerprint opens, through Android Keystore, and others that only the master password (Argon2id) or the words (HKDF-SHA256) open.
- Argon2id (64 MiB, 3 passes) makes guessing the master password slow and expensive, but its strength still depends on you:
  prefer a long phrase. The minimum is 11 characters.
- Passwords live in a Room database encrypted by [SQLCipher](https://www.zetetic.net/sqlcipher/), with a key derived from the master key.
- The words follow [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki) and are not saved anywhere.
- If someone adds a new fingerprint to the phone, Android destroys the fingerprint key. Only the master password or the
  words open the vault then, and you can register the fingerprint again.
- **Without the fingerprint, the master password and the words, the vault cannot be recovered.**
- The cryptography comes from existing libraries: Tink, Bouncy Castle (Argon2id), SQLCipher and Android Keystore itself.

**Current limits:** a rooted phone or a malicious accessibility app can read what is on screen. In the background, Android may
freeze the app: a copied password then disappears a few seconds late, and the vault locks as soon as you come back. If the vault
locks while you are editing, what you typed stays in the app's memory until you open it again.

## How autofill works

- The suggestion shown inside the other app only says "Guarda Senhas". The vault stays locked until you use your fingerprint.
- **Sites:** a password is offered on the saved address and its subdomains, only on https pages and only in known browsers. Any
  app can claim to be showing your bank's site; in that case you see a warning and nothing is suggested.
- **Apps:** the first time, you choose the password. The choice is tied to that app and its signature: a fake copy with the same
  name gets nothing.
- In Chrome, also turn on *Settings → Autofill services → Autofill using another service*.
- It was tested on an emulator with test apps, not yet in real Chrome. There are no suggestions inside the keyboard.

The **CSV has no protection at all**: anyone who opens the file sees every password. After importing or exporting, the app offers to delete it.

## How sync works

- The app only asks Google for the `drive.appdata` permission: it sees its own hidden folder and no other file in your Drive.
- What goes to Drive is the vault, encrypted with AES-GCM under a key derived from the master key, and the copies of the master key
  that only the master password or the words open. Google sees file sizes and when they change, not the content.
- **Whoever gets into your Google account can copy these files and try to guess the master password** for as long as they like.
  Argon2id slows them down, but the real protection is a long phrase. The recovery words cannot be guessed.
- Changing the master password updates every file of the vault on Drive, but someone who copied one before can still try the
  old password on that copy: the vault key stays the same.
- Each phone only writes its own file and reads the others'. The newest version of each password wins; if the same password changed
  on two phones, both are kept, one with "(other version)" in its name.
- It syncs when you open the vault and after every change. A password saved through Autofill goes the next time you open the app.
  The choice of which password belongs to each app is not synced.
- Deleting from Drive asks for your fingerprint and for typing "delete". Other phones notice, stop syncing and keep their passwords.
- It has worked on a phone with a real Google account; two phones at the same time were only tested with a fake Drive.

## How the Chrome extension works

- The PC and the phone exchange encrypted files in the same hidden Drive folder. There is no server of ours, and so no notification
  either: to approve something, you open the app on the phone.
- **Connecting:** the phone reads a QR code on the PC, you type on the phone the 3-digit number shown on the PC, and use your
  fingerprint. The QR code carries a secret that never goes through Drive.
- **The master key never reaches the PC.** It gets a copy of the vault encrypted only for it, with keys agreed through ECDH (P-256),
  HKDF-SHA256 and AES-GCM: Tink on the phone, Web Crypto in the extension.
- The PC is trusted for **15 days**. Then the extension erases the keys and the copy, and opening again takes the number and the
  fingerprint. You can disconnect sooner from either side.
- **Adding, changing or deleting** a password on the PC only takes effect after your OK on the phone.
- **Filling in** happens when you click: the extension does not read pages on its own. Only on https, or on a site running on the PC.

**Limits:** during the 15 days, anyone using your Chrome profile, or malware on the PC, can see the passwords. When you disconnect a
PC you no longer trust, change them. The Google access given to Chrome also reaches the encrypted vault in Drive. A password copied in
the extension is not cleared by itself. Logins inside frames from other sites are not filled in, and the extension does not offer to
save a password typed on a page yet.

## How we know a password leaked

- The app uses [Have I Been Pwned](https://haveibeenpwned.com/Passwords), which collects passwords exposed when sites were hacked.
  It computes the password's SHA-1 and sends **only the first 5 of its 40 characters**. The service returns every code that starts
  the same way, and the comparison happens on the phone. The password, the site and the username never leave it. The service sees
  your IP address, like any site.
- The number counts everyone who used that password: it does not mean your account was hacked.
- With the vault open, it checks new passwords and the ones not checked for a week. On autofill, it checks the site's password,
  waiting 2 seconds at most, and the remaining ones in the background. In that case the vault only closes when the check ends.
- Repeated and weak passwords are found on the device, offline. Strength is measured by
  [zxcvbn](https://github.com/nulab/zxcvbn4j), which mostly knows common English words, so a weak one in another language may pass.

## Build

You need JDK 17 or newer and the Android SDK.

```bash
./gradlew assembleDebug                # APK in app/build/outputs/apk/debug
./gradlew testDebugUnitTest            # tests on the computer
./gradlew connectedDebugAndroidTest    # database tests, on a phone or emulator
```

For sync to work in your own APK, Google has to know it. In [Google Cloud](https://console.cloud.google.com), create a project, enable
the *Google Drive API*, set up the consent screen with the `drive.appdata` scope and create an Android OAuth client ID with the
package `br.app.guardasenhas` and your key's SHA-1 (`./gradlew signingReport`). None of it goes in the code. To use your own signing
key, save it as `app/debug.keystore`; git ignores it.

Found a problem? Open an issue. For a security flaw, use the repository's **Security** tab to report it privately.

## License

[MIT](LICENSE). Third-party components keep their own: Google Play Services (Android SDK terms, only to authorize Drive), SQLCipher (3-clause BSD), Tink (Apache 2.0), Bouncy Castle (MIT), BIP-39 word lists (MIT), [zxcvbn4j](https://github.com/nulab/zxcvbn4j) (MIT), [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded) (Apache 2.0), [qrcode-generator](https://github.com/kazuhikoarase/qrcode-generator) (MIT), [Tabler icons](https://github.com/tabler/tabler-icons) (MIT).
