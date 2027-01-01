# Sign in with SayLo

An app on the same phone can ask SayLo who the user is. SayLo asks the user, and answers only if they allow it.

The app gets the username and the account id. Both are public on the People chain. It gets no key, and it can't read chats or move money. It can post only if it also asks for the `public_feed` permission below, and get free network fees only with `network_fees`. The answer isn't a proof for a server: a modified app could send any account id. Don't use it to unlock anything on a backend.

This is not the device pairing in `feature/sso`, which hands over the private chat key.

## In the app that asks

SayLo's package has to be visible, in the manifest:

```xml
<queries>
    <package android:name="app.saylo.android" />
</queries>
```

Before trusting an answer, check that the installed `app.saylo.android` is signed with this certificate (SHA-256). Anyone can install a different app under that name on a phone without SayLo.

```
81a674eafd836171611586202acb9a6819a68457fdb5238c97f123962d2cc3f3
```

Debug builds are `app.saylo.android.debug`, signed with a development key.

Ask with an explicit package and for a result. With a plain `startActivity` Android doesn't tell SayLo who is calling, so SayLo refuses.

```kotlin
val intent = Intent("app.saylo.action.CONNECT").setPackage("app.saylo.android")
launcher.launch(intent) // ActivityResultContracts.StartActivityForResult
```

On `RESULT_OK` the extras are:

| Extra | Type | |
|---|---|---|
| `version` | Int | `1` |
| `username` | String | `alice.01` |
| `account_id` | ByteArray | 32 bytes |
| `permissions` | Array of String | what the user granted, possibly empty |

On `RESULT_CANCELED`, `error` is `denied` or `no_account`. It's missing if the user left with the home button and SayLo was closed. SayLo gives `no_account` in more than one case, so don't tell the user that they have no account: say that SayLo isn't ready.

## Still connected?

The user can disconnect the app in SayLo's settings. Check when the app starts, off the main thread, and sign the user out on `false`:

```kotlin
val status = contentResolver.call(Uri.parse("content://app.saylo.android.connect"), "status", null, null)
val connected = status?.getBoolean("connected") == true
```

If the call throws or returns null, SayLo is missing or older than this feature.

The same bundle has `permissions`, an array of String with what the app may do now.

## Publishing a public feed

An app can also ask to publish for the user. Add the permission to the same request:

```kotlin
intent.putExtra("permissions", arrayOf("public_feed"))
```

SayLo tells the user that the app will publish publicly in their name without asking each time. The user allows everything or nothing. Permissions SayLo doesn't know are left out of the answer. Each sign-in replaces the one before it: asking again without `permissions` drops the permission.

Then publish, off the main thread. The call can take up to 45 seconds:

```kotlin
val extras = Bundle().apply {
    putByteArray("feed", feed) // 1 to 8192 bytes
    putByteArray("based_on", hash) // leave out if there was no feed
    putByteArray("profile_photo", photo) // optional, see below
}
val answer = contentResolver.call(Uri.parse("content://app.saylo.android.connect"), "publish_feed", null, extras)
val published = answer?.getBoolean("published") == true
```

SayLo doesn't look inside `feed`. An account has one feed per app, and publishing replaces the whole of it. `based_on` is the blake2b-256 hash of the feed bytes the app read from the network before changing them. If the network holds something else, SayLo answers `conflict` and sends nothing.

`profile_photo` is the photo of the user's profile in the app: a WebP of at most 2000 bytes and 512 pixels a side, or an empty array if there is none. Once the feed is published, SayLo offers it to the user as their photo in SayLo too. It isn't used until they choose it, and SayLo doesn't tell the app. A photo that breaks these limits is ignored without an error. Older versions of SayLo ignore the extra.

When `published` is false, `error` is one of:

| Error | |
|---|---|
| `not_allowed` | not connected, or without `public_feed` |
| `locked` | SayLo is locked. Send the sign-in request again: SayLo asks for the PIN, then the question. Publish within a minute |
| `invalid` | wrong size or wrong extras |
| `conflict` | read the feed again and redo the change |
| `no_space` | the account has no room left. Nothing was sent |
| `no_allowance` | the network does not let the account publish yet. Nothing was sent. Older versions of SayLo answer `no_space` |
| `too_often` | less than 10 seconds since this app's last attempt that reached the network, a `conflict` included. `locked`, `not_allowed` and `invalid` don't count |
| `offline` | no usable answer from the network. The feed may have been stored: read it before trying again |

### Images

An app with `public_feed` can store the images of its posts before publishing the feed. Off the main thread again, up to 3 minutes each:

```kotlin
val extras = Bundle().apply { putByteArray("media", bytes) } // 1 to 95000 bytes
val answer = contentResolver.call(Uri.parse("content://app.saylo.android.connect"), "store_media", null, extras)
val hash = answer?.takeIf { it.getBoolean("stored") }?.getByteArray("hash") // blake2b-256 of the bytes
```

Put the hash in the feed. The bytes go on the Bulletin chain unencrypted, where anyone can read them over bitswap and check the hash. SayLo doesn't look inside them, so **remove the metadata first**: photos often carry the place where they were taken.

The errors are the ones above, without `conflict` and `too_often`. Images don't count against the 10 seconds between posts. After `offline`, send the same bytes again: if they were stored, SayLo answers with the hash and pays nothing.

A failed answer can also have a `detail`: up to 200 characters in English that say where it stopped (`keys`, `check`, `claim` or `store`, with the part of the claim if there is one) and why, for example `claim/proof: timed out`. It is there to look into a problem. Don't build logic on it, the text can change.

The chain keeps an image for about four weeks and it can't be deleted earlier. SayLo pays for the second half right after storing it. If that fails the image is stored all the same, for about two weeks, and sending the same bytes again tries once more. A person has 100 claims every two weeks, each image takes one, and SayLo's chat photos use the same claims. `no_space` means that no more than half are left, which SayLo keeps for the chats.

### Reading a feed

A feed is a statement on the People chain's statement store. Topic 1 and the channel are both

```
blake2b256("saylo:feed:v1:" + package name + ":" + account id)
```

with the text in UTF-8 and the account id as its 32 raw bytes. The package is the one that published: a debug build with its own package name has its own feeds. A debug SayLo is the exception: it drops a final `.debug` from the package, so test builds use the public feeds. Anyone can write under a topic, so check that the signature is valid and that the signer is the account in the topic. If there are several, the one with the highest expiry counts.

### Reading everybody's feed

Topic 2 is the same for all the feeds of an app, so one subscription finds authors the reader doesn't know yet:

```
blake2b256("saylo:feeds:v1:" + package name)
```

Check the signer first: topic 1 has to be the feed topic of the account that signed. Feeds published by an older SayLo have no topic 2, until their author publishes again.

### Room

The People chain gives an account little room, and SayLo's own messages need it. Feeds have a lower priority than those messages, so when the account is full the node refuses the feed instead of dropping a message. The other way round, a new message can push a feed out. Keep a copy of what the user wrote, and don't promise that a post stays online.

Disconnecting stops publishing at once. It doesn't take down what is already on the network.

## Free network fees

A registered person can claim PGAS, a token that pays fees on Asset Hub and costs nothing. An app whose users aren't registered can ask SayLo to claim some for an account of its own. Ask for the `network_fees` permission when signing in, alone or together with the other:

```kotlin
intent.putExtra("permissions", arrayOf("network_fees"))
```

Call it before sending a transaction, off the main thread. It can take up to 2 minutes:

```kotlin
val extras = Bundle().apply { putByteArray("account", accountId) } // 32 bytes, an account on Asset Hub
val answer = contentResolver.call(Uri.parse("content://app.saylo.android.connect"), "network_fees", null, extras)
val ready = answer?.getBoolean("ready") == true
```

`ready` means that the account has PGAS for its next fees. SayLo looks at the balance first and claims only when less than a fifth of a claim is left, so calling every time is fine. A claim is 0.06 PGAS. Sending USDC costs about 0.0009.

When `ready` is false, `error` is one of:

| Error | |
|---|---|
| `not_allowed` | not connected, or without `network_fees` |
| `locked` | SayLo is locked. Send the sign-in request again, as for a feed |
| `invalid` | the account isn't 32 bytes |
| `daily_limit` | this app has used its 5 claims of the day, or the person has used all of theirs. It starts again at midnight UTC |
| `not_ready` | the person isn't registered yet, or the registration is still being processed |
| `offline` | no usable answer from the network. The claim may have gone through: call again, SayLo checks the balance before claiming |

None of these has to stop a payment: the account can still pay the fee with its own money.

An older SayLo leaves `network_fees` out of the granted permissions and answers the call with null.

PGAS pays the fees only of transactions in the new format, version 1 or 2 of the transaction extensions. It doesn't pay deposits, and it isn't money: don't show it as a balance.

The chain shows that a registered person claimed for the account. It doesn't show which person. The app knows both the username and the account, so it must not put them together anywhere else.

## In SayLo

- `feature/app-connect`: the rules, the list of connected apps and the question.
- `AppConnectActivity` in `app`: the entry point. It takes the caller from `getCallingPackage()`, never from the intent.
- A connected app is a package name plus its signing certificate. If either changes, it has to ask again.
- `PublicFeedPublisher` picks the topic, the channel and the priority, signs and sends. The app only gives the bytes.
- `NetworkFeesSponsor` checks the balance and claims. `DailyFeeClaims` keeps the limit of each app.
- Under the panic PIN SayLo answers `no_account`, as an empty install would.
