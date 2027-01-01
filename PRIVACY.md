# Privacy

*For SayLo 0.1.0-beta.12. Last changed on 1 January 2027.*

SayLo is free and open source software on a public blockchain network. It is self-custodial: your keys stay with you. The project runs no backend, has no accounts of its own, shows no ads and collects no statistics about you. We can't read your messages, and we don't know who uses the app.

## What stays on your phone

Your keys, messages, contacts, groups and settings. If you delete the app they go with it, unless you made a backup. The message database is encrypted with a key kept by your phone. Photos, voice messages and other files are protected only by the phone's own encryption. The same goes for settings, group lists and messages scheduled for later. A backup is a file you save where you like, locked with your password.

## What leaves your phone

- **Messages, photos and call set-up** travel encrypted through computers of the Polkadot network, run by many different operators. They can't read the content.
- **Photos and other attachments** are stored, encrypted, on public Polkadot storage servers for a limited time. Neither you nor we can delete them earlier. SayLo removes hidden data, such as the place, from photos, videos and voice messages before sending them. Files sent as documents go as they are.
- **Calls** connect the two phones directly, so the other person's phone can see your internet address. To set the call up, SayLo contacts public STUN servers run by Nextcloud and Framasoft, which see your address too. The same happens when you answer a call. SayLo reminds you before your first call to each person, not when you answer.
- **Group messages** go to each member as a separate encrypted copy. If you and a member aren't contacts, a member who knows you both passes your message on. That member is in the group and can read it. Your signature lets the others check that nobody changed it.
- **Joining a group** needs your yes. Until then the group hears nothing from you, except a short "no" if you decline. Once you're in, the members see your name and which of them you already chat with, because SayLo uses that to pass messages on.
- **A group invite link** shows your account and the group's name to anyone who has it. It doesn't show members or messages. That part of the link comes after the #, so the browser doesn't send it to the website that opens it. Whoever asks to join sends you an encrypted message, and only you can let them in.
- **A hidden mark** in your first message to a contact tells their app that you use SayLo. It travels inside the encrypted message, and you can turn it off. Nicknames, timers and groups show it too.
- **Your profile photo**, if you choose one, goes to a contact inside an encrypted message, after the next one you send them. Only contacts your phone knows to be on SayLo get it. They can keep a copy. SayLo shrinks it and removes hidden data first.
- **Apps you sign in to with SayLo** learn your username and your account, only if you allow it. They get no key and can't read your chats. An app can also ask to publish public posts in your name. If you allow that, posts and their pictures go on the Polkadot network unencrypted, where anyone can read and copy them. SayLo doesn't ask you about each one. You can disconnect an app in Settings, but what it already published isn't taken back.
- **A computer you link** gets your chats, except the hidden ones, and the key that opens the messages sent to you. It never gets your recovery phrase. The two devices sync directly with each other, and to find each other they use the same STUN servers as calls. SayLo asks for your PIN, or your phone's lock if you haven't set one, before linking. Link only a computer you trust. If you remove it later, it keeps what it already has, including that key.
- **The check for new versions** reads a small file on SayLo's website once a day. GitHub hosts it and sees your internet address. SayLo sends nothing about you, and you can turn the check off.
- **GIFs and stickers from your keyboard** are found by the keyboard, not by SayLo. What you search for goes to whoever makes your keyboard, under their rules.
- **Written-out voice messages and dictated ones** are made on your phone, and the sound is not sent anywhere for this. The first time you ask for one, SayLo downloads the speech recognizer's files from GitHub, which sees your internet address. The text is kept only while the app is open.
- **Photo links** for people whose app can't show a photo open a small page hosted on GitHub. GitHub sees the visit. The key that unlocks the photo is in the part of the link that browsers don't send.

## What others can see

- Your username and your account are public on the Polkadot network, permanently.
- If you use the same photo in SayLo and in an app with public posts, people can tell that both are you. SayLo takes a photo from another app only if you ask for it.
- Someone watching the network can see that you received a chat request, and when activity happens.
- The network computers you connect to can see your internet address. A VPN hides it from them.
- There is no forward secrecy yet. If someone recorded your encrypted messages from the network and later got your recovery phrase or your phone's keys, they could read those old messages too.
- The app lock, hidden chats and the panic PIN stop someone who picks up your phone. They are not a second layer of encryption, and they don't hold against someone with special tools. Whoever knows your main PIN can tell that hidden chats are set up.
- The people you write to can keep, copy or photograph what you send. Disappearing messages clear both phones only when both use SayLo. The same goes for deleting a message for everyone: the Polkadot app shows "Message deleted" instead, and may keep the original in its edit history.

## Google parts

SayLo doesn't use Google's push notifications. QR codes are read on your phone by ZXing, an open source library. The app still contains some closed source Google libraries inherited from the original app, for passkeys, device checks and push messages. The passkey one runs only if you choose to back up with a passkey. We can't vouch for everything those libraries do.

## The website

The website is hosted by GitHub, which sees your visit. It has no cookies or statistics of ours. The page about the Kusama idea loads a font from Google.

## Permissions

Camera, microphone, notifications and battery access are asked for only when a feature needs them. You can refuse, and only that feature stops working.

## Questions

Open an issue on this project's GitHub page. Issues are public: don't put your recovery phrase, messages or anything personal in them.
