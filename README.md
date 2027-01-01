# SayLo

**Say it low.** A private messenger for the Polkadot network, for Android 10 or later. It does chat, and nothing else.

**[Website](https://thewhiterabbitm.github.io/saylo/)** · **[Download](https://github.com/TheWhiteRabbitM/saylo/releases)**

Free and open source software (FOSS), self-custodial, peer-to-peer where it can be, and built on a public blockchain. No company behind it, no servers of ours, no tracking, no token.

SayLo's own code is all open source, but the app still includes a few closed Google libraries inherited from the original: see [Google parts](./PRIVACY.md#google-parts).

> [!WARNING]
> Version 0.1.0-beta.12 is a test version. Its newest features passed automatic tests but have had little use on real phones. It has not been audited and it uses the real Polkadot network. Don't rely on it where a mistake could put you at risk.

SayLo is an independent project. It is a modified version of [polkadot-android-community](https://github.com/paritytech/polkadot-android-community), the open source code of the Polkadot app published by Parity, taken at commit `735d7550` (that repository is now archived, and we follow its successor, [trinity-user-agents](https://github.com/paritytech/trinity-user-agents), for fixes) and changed from December 2026 onwards. Parity, the Web3 Foundation and the Polkadot Community Foundation did not make, review or endorse it. If something is wrong with SayLo, please report it here and not to them.

## What it does

- One-to-one chat with people on SayLo and on the Polkadot app, end-to-end encrypted
- View-once messages and photos between SayLo users, and scheduled messages
- Groups between SayLo users, with photos, voice messages, polls and timers. Members who aren't contacts reach each other through a member who knows both
- Invite people to a group with a link or a QR code. Whoever made the group decides who gets in, and nobody is added without saying yes
- Up to five chats pinned at the top of the list
- A badge on contacts who use SayLo, and a notice when a new version is out
- A profile photo that only your SayLo contacts receive
- Sign in to other apps on your phone with your username, if you allow it: see [Sign in with SayLo](./docs/sign-in-with-saylo.md)
- Photos, GIFs (also from the keyboard), voice messages, voice and video calls
- Voice messages written out as text on the phone itself, in English, Italian, Spanish, Portuguese, French and German, with [TinyASR](https://github.com/dkaraush/tinyasr) by Telegram
- Dictation with the same recognizer: speak, check the words, send them as a normal message
- Text, links and photos shared from other apps into a chat
- Your one-to-one chats on a Windows computer with SayLo for PC, linked with a QR code. The recovery phrase stays on the phone
- Contact check by scanning a QR code, to be sure nobody is in the middle
- Message database encrypted on the phone
- Deleting a message for yourself or for everyone, with limits on the Polkadot app
- Disappearing messages, hidden chats, a panic PIN and a screen shield
- Chat backup in a file only your password opens
- Notifications without a push server: a check about every 15 minutes, less often while the phone sleeps, or a permanent connection if you turn it on
- English, Italian, Spanish, German and French

There is no wallet screen, and SayLo doesn't send or collect payments.

## How much do you have to trust us?

As little as we can manage:

- **Self-custodial.** Your keys are created and kept on your phone. Not your keys, not your chats.
- **No backend.** Messages go through public nodes of the Polkadot network, run by independent operators. SayLo can switch between them.
- **End-to-end encrypted.** The nodes relay ciphertext. You don't have to trust them with the content.
- **Verifiable.** The code is here under the GPL. Read it, fork it, build it yourself.

And where it isn't trustless or permissionless yet: registering a new username still needs an authorised app, nodes can see metadata such as your internet address, there is no forward secrecy yet, and this code has had no external audit. Don't trust, verify.

## Before you install

- **You need a Polkadot username.** SayLo can't register new ones yet. Create it in the official Polkadot app, then import the account with its recovery phrase. Type the phrase only on your own phone. Nobody from this project will ever ask you for it.
- **One app at a time.** An account is active in either SayLo or the Polkadot app.
- **People on the Polkadot app get no alert for your messages.** They see them when they open their app.
- **Private doesn't mean invisible.** Read [PRIVACY.md](./PRIVACY.md) for what others can still see.

## Build it yourself

You need JDK 21, the Android SDK (platform 36), NDK 29.0.14206865, Rust with `cargo-ndk`, Node.js 24 and Python 3. Linux is what we build on.

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
cargo install cargo-ndk

cp local.properties.example local.properties              # then set the SDK and NDK paths
cp app/google-services.example.json app/google-services.json
keytool -genkeypair -keystore develop_key.jks -alias dev -keyalg RSA -keysize 2048 -validity 10000
# put the password you chose in CI_KEYSTORE_PASS and CI_KEYSTORE_KEY_PASS

./gradlew assembleVanillaDebug
```

Always build the `vanilla` flavor. The Google file is a placeholder the build tools insist on: it connects to nothing. The networks and nodes SayLo uses are in [`saylo_config.json`](./tools/remoteconfig/impl/src/main/assets/saylo_config.json).

For the signed version, set the four `RELEASE_KEYSTORE_*` values and run `./gradlew assembleVanillaRelease -Psaylo.splitAbi=true`.

The rest of [`docs/`](./docs) comes from the original project and may describe parts SayLo doesn't use.

## Licence

[GNU General Public License v3.0](./LICENSE), like the original. The original code belongs to its authors. The speech recognizer, [TinyASR](https://github.com/dkaraush/tinyasr), is under the [Apache License 2.0](./bindings/tinyasr/rust/tinyasr/LICENSE). The message database uses SQLCipher, copyright Zetetic LLC, under its [BSD-style licence](https://www.zetetic.net/sqlcipher/license/). Polkadot is a trademark of its owner, and it is named here only to say what SayLo works with.
