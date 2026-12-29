# Privacy

*For SayLo 0.1.0-beta.9. Last changed on 29 December 2026.*

SayLo is free and open source software on a public blockchain network. It is self-custodial: your keys stay with you. The project runs no backend, has no accounts of its own, shows no ads and collects no statistics about you. We can't read your messages, and we don't know who uses the app.

## What stays on your phone

Your keys, messages, contacts, groups and settings. If you delete the app they go with it, unless you made a backup. The message database is encrypted with a key kept by your phone. Photos, voice messages and other files are protected only by the phone's own encryption. A backup is a file you save where you like, locked with your password.

## What leaves your phone

- **Messages, photos and call set-up** travel encrypted through computers of the Polkadot network, run by many different operators. They can't read the content.
- **Photos and other attachments** are stored, encrypted, on public Polkadot storage servers for a limited time. Neither you nor we can delete them earlier. SayLo removes hidden data, such as the place, from photos, videos and voice messages before sending them. Files sent as documents go as they are.
- **Calls** connect the two phones directly, so the other person's phone can see your internet address. To set the call up, SayLo contacts public STUN servers run by Nextcloud and Framasoft, which see your address too. SayLo reminds you before your first call to each person.
- **Group messages** go to each member as a separate encrypted copy. If you and a member aren't contacts, a member who knows you both passes your message on. That member is in the group and can read it. Your signature lets the others check that nobody changed it.
- **A group invite link** shows your account and the group's name to anyone who has it. It doesn't show members or messages. That part of the link comes after the #, so the browser doesn't send it to the website that opens it. Whoever asks to join sends you an encrypted message, and only you can let them in.
- **A hidden mark** in your first message to a contact tells their app that you use SayLo. It travels inside the encrypted message, and you can turn it off. Nicknames, timers and groups show it too.
- **The check for new versions** reads a small file on SayLo's website once a day. GitHub hosts it and sees your internet address. SayLo sends nothing about you, and you can turn the check off.
- **GIFs and stickers from your keyboard** are found by the keyboard, not by SayLo. What you search for goes to whoever makes your keyboard, under their rules.
- **Photo links** for people whose app can't show a photo open a small page hosted on GitHub. GitHub sees the visit. The key that unlocks the photo is in the part of the link that browsers don't send.

## What others can see

- Your username and your account are public on the Polkadot network, permanently.
- Someone watching the network can see that you received a chat request, and when activity happens.
- The network computers you connect to can see your internet address. A VPN hides it from them.
- The people you write to can keep, copy or photograph what you send. Disappearing messages clear both phones only when both use SayLo. The same goes for deleting a message for everyone: the Polkadot app shows "Message deleted" instead, and may keep the original in its edit history.

## Google parts

SayLo doesn't use Google's push notifications. QR codes are read on your phone by ZXing, an open source library. The app still contains some closed source Google libraries inherited from the original app, for passkeys, device checks and push messages. The passkey one runs only if you choose to back up with a passkey. We can't vouch for everything those libraries do.

## The website

The website is hosted by GitHub, which sees your visit. It has no cookies or statistics of ours. The page about the Kusama idea loads a font from Google.

## Permissions

Camera, microphone, notifications and battery access are asked for only when a feature needs them. You can refuse, and only that feature stops working.

## Questions

Open an issue on this project's GitHub page. Issues are public: don't put your recovery phrase, messages or anything personal in them.
