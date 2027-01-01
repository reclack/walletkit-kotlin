# walletkit (Kotlin)

Take a Reclack payment inside your own Android app, and sign somebody in
with a wallet they already own.

The Kotlin sibling of [`@reclack/walletkit`](https://github.com/reclack/walletkit),
[`reclack_walletkit`](https://github.com/reclack/walletkit-flutter) and
[`ReclackWalletKit`](https://github.com/reclack/walletkit-swift), with the same contract behind all four.

- **No key material, ever.** The wallet signs; this library carries the
  result. Nothing here reads, stores or asks for a seed phrase or a private
  key.
- **No secret key.** An app bundle is readable by anyone who downloads it, so
  a secret key passed to `Reclack` throws at construction.
- **No wallet SDK.** `WalletConnector` is an interface with no implementation
  here, because an Android app brings its own: WalletConnect, Coinbase,
  MetaMask's, or one you wrote.
- **A refresh token is single use.** The exchange is behind a mutex, so two
  callers expiring together refresh once; a second exchange would present a
  spent token and the session family would be revoked.
- **Typed refusals.** Every failure is a `WalletKitException` with a reason, so
  a screen switches on `needsSignIn` rather than matching message strings.

## Take a payment

Create the checkout on your server with your secret key and send the app its
reference. The app never needs a key for this.

```kotlin
val reclack = Reclack()

val open = reclack.checkout.launch(
    context,
    reference,
    LaunchOptions(
        onSuccess = { payment -> /* move them along */ },
        onError = { message -> show(message) },
        onClose = { finish() },
    ),
)
```

`launch` opens the hosted checkout in a Custom Tab over your app. Pass
`mode = CheckoutLaunchMode.EXTERNAL` to use the browser as its own task
instead.

### Coming back

A phone has no iframe to listen to, so a launched checkout finishes the way a
web redirect does. Set the checkout's `redirect_url` to your own deep link,
and hand the url you receive to the checkout you opened:

```kotlin
// In onNewIntent, or wherever your app handles its deep links.
intent.data?.let(open::complete)

val outcome = open.result()
if (outcome.isPaid) {
    // outcome.transaction is the hash, where the return url carried one.
}
```

Anything the url does not say is read as cancelled rather than paid. A payer
who closes the tab must never look like money arriving.

> **`PAID` is not settled.** It reports what one device believes, and a
> device is not where money settles. Move somebody along with it; release
> what they bought on the webhook.

### Creating a checkout from the app

For an app with no server of its own to call. Needs a publishable key, and
can set less than a server can.

```kotlin
val reclack = Reclack(publicKey = "pk_live_…")

val session = reclack.checkout.initialize(
    CheckoutParams(amount = "20.00", redirectUrl = "yourapp://pay/done"),
)

reclack.checkout.launch(context, session.reference)
```

## Paying in your own screen

Where you would rather not hand the payer to a web page at all, run the
payment against a wallet you connected yourself. The runner does what the
hosted checkout does, in the same order and against the same contract.

```kotlin
val runner = PaymentRunner(connector, reclack.client)

runner.pay(
    checkout = reclack.checkout.read(reference),
    network = network,
    payer = address,
).collect { step ->
    when (step.stage) {
        PaymentStage.APPROVING -> {}  // the allowance a subscription needs
        PaymentStage.SIGNING -> {}    // approving in their wallet
        PaymentStage.SUBMITTED -> {}  // step.txHash exists; not a payment yet
        PaymentStage.SETTLED -> {}    // Reclack says the chain agrees
        else -> {}
    }
}
```

The approval is bounded by what the merchant quoted, never unlimited: a
contract bug or a stolen key then costs what somebody agreed to rather than
the wallet.

## Install

```kotlin
dependencies {
    implementation("com.reclack:walletkit:0.1.0")
}
```

`minSdk 24`, and your app needs `compileSdk 35` or later: the picker brings
Compose, and Compose requires it of everything downstream. Nothing here needs
a particular `targetSdk`.

Or straight from GitHub through JitPack, for a fix that is merged but not
published:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        maven("https://jitpack.io")
    }
}

// build.gradle.kts
dependencies {
    // A tag, a branch as "master-SNAPSHOT", or a commit.
    implementation("com.github.reclack:walletkit-kotlin:v0.1.0")
}
```

## Use

```kotlin
val kit = ReclackWalletKit.create(
    context = applicationContext,
    baseUrl = "https://api.reclack.com",
    connector = MyWalletConnector(),   // your WalletConnect or other SDK
)

// Cold start: a stored token is not a live session, so ask.
val existing = kit.restore()

// Sign in: connect, challenge, sign, verify.
val result = kit.connectAndSignIn()

// Everything else.
val snapshot = kit.client.me()
kit.signOut()
```

Every call is a `suspend` function and does its I/O on `Dispatchers.IO`.

The message is signed exactly as Reclack minted it and echoed back
unchanged. Rebuilding it on the client will be refused: Reclack compares it
against its own copy, down to the timestamp.

## Connecting a wallet

Bring your own wallet SDK, implement `WalletConnector`, and the connect
surface comes with it:

```kotlin
val result = connector.open(
    ConnectRequest(
        family = ChainFamily.EVM,
        chainId = 8453,
        intent = listOf(ConnectIntent.ADDRESS, ConnectIntent.BALANCE),
        assets = listOf(
            ConnectAsset(chainId = 8453, token = usdc, decimals = 6, symbol = "USDC"),
        ),
    ),
    onConnect = { address = it.address },
    onCancel = { finish() },
    onError = { show(it) },
)
```

Closing the sheet is `onCancel`, not `onError`. A screen that shows a red
banner because somebody changed their mind is a screen that nags.

`intent` takes a list because an address and a balance are not alternatives.
Asking for a balance needs an asset to be a balance of, which is why
`assets` carries the chain, the token and its decimals.

`result.balances` holds one entry per asset that answered. An asset whose
node would not answer is absent rather than zero: not knowing and holding
nothing are different facts, and a checkout that treats them alike tells
somebody they are broke.

There is no `variant`. A wallet picker on a phone is a sheet, so the choice
the browser package offers between inline and modal does not arise.

### Which chain

`WalletConnection` carries `chain` as a CAIP-2 id, as `eip155:8453` or
`solana:mainnet`, rather than a number. Not every chain has a numeric id:
Solana names its clusters, and a `Long` cannot hold one. `chainId` is still
there and derives from it, giving `null` off EVM rather than a plausible
wrong number.

That id goes up with the challenge, along with `chain_family`, so the engine
knows which signature scheme it is verifying rather than inferring it from the
shape of the address.

## Which wallet

The wallets your app can offer come from Reclack's public configuration, not
from a list in the APK: copies drift, and a wallet that changes its scheme
should not need an app release.

```kotlin
val catalog = WalletCatalog(client).fetch()
val installed = installedWallets(context, catalog)

val offer = catalog.filter { it.reachable && it.signs(ChainFamily.EVM) }
```

`fetch()` never throws. An empty catalogue is a working picker with nothing in
it rather than a screen that fails to open.

`reachable` is false for a transport this build does not carry. Such a row is
listed and not offered, which is far better than one that silently does
nothing when tapped.

`installedWallets` is best effort, deliberately. Android 11 and later answer
only for schemes declared in the manifest's `<queries>`, so an undeclared
wallet reads as not installed. It is then offered rather than hidden: a wallet
somebody holds that we failed to detect must still be reachable.

```xml
<queries>
    <intent>
        <action android:name="android.intent.action.VIEW" />
        <data android:scheme="metamask" />
    </intent>
</queries>
```

### The picker

```kotlin
var choosing by remember { mutableStateOf(false) }

if (choosing) {
    WalletPickerSheet(
        model = WalletPickerModel(
            source = catalog,
            installed = installed,
            family = ChainFamily.EVM,
        ),
        onChoose = { wallet ->
            choosing = false
            connect(wallet)
        },
        onDismiss = { choosing = false },
        theme = theme,
    )
}
```

Five wallets, then a counted door to the rest. A sheet that opens onto
sixty-eight rows asks somebody to read a directory; almost everybody holds
one of the first few, and the long tail is a search away rather than in the
way. Behind the door is a four-column grid, because a logo is what people
recognise and four to a row puts twenty on screen instead of six.

`WalletPickerSheet` is a `ModalBottomSheet`. If your app already owns its
sheet, or wants the picker inline, compose `WalletPicker` instead and keep
the sheet:

```kotlin
WalletPicker(
    model = model,
    palette = rememberWalletPalette(theme),
    onChoose = ::connect,
)
```

Tapping a row that is installed connects. Tapping one that is not opens its
store page. Tapping one whose transport this build does not carry does
nothing, and the row says so rather than looking merely broken. That decision
is `WalletPickerModel.choice`, which is plain Kotlin and tested as such.

Logos for sixty-eight wallets ship inside the AAR, the same files the
browser, Flutter and Swift packages use. Bundled rather than fetched: a
picker that reaches out for sixty-eight images shows sixty-eight grey squares
on a slow connection, and a wallet list is the first screen somebody judges
you by. They live in `assets/` rather than `res/drawable` so the filenames
stay byte-identical across all four packages. A wallet with no artwork draws
its initial instead.

The sheet follows `WalletKitTheme`, not your Material theme, so a merchant's
brand colour reaches it. With `ThemeMode.SYSTEM` it follows the phone.

#### What the picker costs you

Compose, pinned through `compose-bom:2026.06.01`. That is not the newest BOM,
deliberately: from Compose 1.12 the libraries demand `compileSdk 37` of
everything that depends on them, and an SDK that forces every app taking it
onto a brand new compileSdk for the sake of one sheet is an SDK people pin to
the previous version of. This library stays on `compileSdk 36`. Raise both
together when your apps are ready.

If your app is Views rather than Compose, none of the above is reachable and
the catalogue above still is: build your own sheet from it.

## Where the session lives

`EncryptedSessionStore` by default: preferences encrypted with a key held in the
Android keystore. A refresh token is a credential with a long life, so it
belongs nowhere else. Pass your own `SessionStore` if your app already wraps the
keystore.

## Reference

### `Reclack`

| Argument | Type | Default | What it does |
| --- | --- | --- | --- |
| `publicKey` | `String?` | none | Publishable key, for `checkout.initialize`. A secret key throws |
| `apiUrl` | `String` | `https://api.reclack.com` | A different deployment, such as a sandbox |
| `checkoutOrigin` | `String` | `https://pay.reclack.com` | Where the hosted checkout is served |
| `appName` | `String?` | none | Sent as `Reclack-Client`, so your app is named in logs |
| `http` | `OkHttpClient` | its own | A client to share, for interceptors you already have |

### `checkout`

| Method | Returns | What it does |
| --- | --- | --- |
| `initialize(params)` | `CheckoutSession` | Creates a checkout with the publishable key |
| `read(reference)` | `Checkout` | Reads one your server created |
| `url(reference, theme)` | `String` | Where the hosted page is |
| `redirect(context, reference, theme, mode)` | `Boolean` | Opens it and forgets about it |
| `launch(context, reference, options)` | `LaunchedCheckout` | Opens it and tells you how it ended |

`launch` and `redirect` take a `Context` because a Custom Tab is started
from one.

### `CheckoutParams`

| Field | Type | What it does |
| --- | --- | --- |
| `priceId` | `String?` | The catalogue price to sell. Recurring prices start a subscription |
| `amount` | `String?` | What to charge with no price, as `"100.00"`. A `priceId` wins |
| `networks` | `List<String>?` | The chains to offer, the first leading |
| `customer` | `Map<String, String>?` | What you know about the payer. Shown, never trusted as identity |
| `redirectUrl` | `String?` | Your deep link, which is how a launched checkout comes back |
| `feePayer` | `String?` | Who bears the fees. The merchant by default |
| `expiresIn` | `Int?` | How long the page stays payable, in seconds |

### `LaunchOptions`

| Field | Type | Default | What it does |
| --- | --- | --- | --- |
| `mode` | `CheckoutLaunchMode` | `IN_APP` | A Custom Tab over your app, or the browser |
| `theme` | `WalletKitTheme?` | none | How the page looks. Merchant branding wins |
| `onReady` | `((String) -> Unit)?` | none | The page is open |
| `onSuccess` | `((CheckoutOutcome) -> Unit)?` | none | Paid, as far as this device knows |
| `onError` | `((String) -> Unit)?` | none | A message a person can read |
| `onClose` | `(() -> Unit)?` | none | They closed it, or came back without paying |

### `LaunchedCheckout`

| Member | Type | What it does |
| --- | --- | --- |
| `reference` | `String` | The checkout this opened |
| `url` | `String` | The page that was opened |
| `result()` | `suspend CheckoutOutcome` | Suspends until it finishes, one way or another |
| `isDone` | `Boolean` | Whether it already finished |
| `complete(uri)` | `Unit` | Reads the deep link it came back to |
| `close()` | `Unit` | Gives up, for a tab you dismissed |

`CheckoutOutcome` carries `status` (`PAID`, `CANCELLED`, `FAILED`),
`reference`, `transaction` and `message`, with `isPaid` for the common check.

### `ConnectRequest`

| Field | Type | Default | What it does |
| --- | --- | --- | --- |
| `family` | `ChainFamily` | `EVM` | Which wallets to offer |
| `chainId` | `Long?` | none | Require this chain, switching the wallet if needed |
| `intent` | `List<ConnectIntent>` | `[ADDRESS]` | What to return |
| `assets` | `List<ConnectAsset>` | `[]` | What to read a balance of |

`ConnectAsset` takes `chainId`, `token`, `decimals`, `family` and `symbol`.

There is no `variant` and no `keepAlive`. A wallet picker on a phone is
always a sheet, and a connection stays open until you disconnect it.

### `connector.open`

| Argument | Called with |
| --- | --- |
| `request` | The `ConnectRequest` above |
| `onConnect` | `ConnectResult`: address, chain, chainId, connector, family, balances |
| `onCancel` | nothing, the person closed the sheet |
| `onError` | a message a person can read |

Balances come back as `BigInteger`, in the asset's smallest unit.

### `WalletKitTheme`

| Field | Type | Default | What it does |
| --- | --- | --- | --- |
| `mode` | `ThemeMode` | `SYSTEM` | `LIGHT`, `DARK`, or the phone's setting |
| `brand` | `String?` | Reclack's | Worn by the primary action, as `#rrggbb` |
| `radius` | `Float?` | none | The corner radius surfaces use |
| `fontFamily` | `String?` | inherited | The type family |

Colours must be `#rrggbb`. Anything else is ignored and the default stands,
so a value from an API response can never end up inside a style.

### `PaymentRunner`

| Argument | Type | Default | What it does |
| --- | --- | --- | --- |
| `connector` | `WalletConnector` | required | The wallet that signs |
| `client` | `ReclackClient` | required | Where the hash is confirmed |
| `planner` | `PaymentPlanner` | its own | The calldata builder, for a test |
| `pollMillis` | `Long` | 3000 | How often to ask whether it settled |
| `deadlineMillis` | `Long` | 180000 | How long to keep asking |

`pay()` is a `Flow<PaymentProgress>` with a `stage` of `CHECKING`,
`APPROVING`, `WAITING_FOR_APPROVAL`, `SIGNING`, `SUBMITTED`, `CONFIRMING`
or `SETTLED`.

### `WalletConnector`

Six members are required: `address`, `chain`, `name`, `connect()`,
`disconnect()` and `signPersonalMessage()`. `family` defaults to EVM, so a
connector written before Solana existed still conforms. Three more have
defaults that report they are unavailable, so a connector that only signs in
compiles unchanged: `sendTransaction()`, `receipt()` and `ethCall()`. Paying
needs the first two; a balance needs the third.

`chain` is CAIP-2, not a number: `eip155:8453`, `solana:mainnet`.

### `WalletKitException`

Every failure. `reason` is one of `CHALLENGE_EXPIRED`, `SIGNATURE_INVALID`,
`WALLET_LINKED_ELSEWHERE`, `SESSION_REPLAYED`, `SESSION_REVOKED`,
`SESSION_EXPIRED`, `NOT_SIGNED_IN`, `WALLET_REJECTED`,
`WALLET_NOT_CONNECTED`, `WRONG_CHAIN`, `CONTRACT_MISSING`, `RATE_LIMITED`,
`INVALID_REQUEST`, `UNAVAILABLE` or `UNKNOWN`. `needsSignIn` covers the four
that only signing in again fixes.

## What it does not do

No swaps, and no key material. A signature proves who somebody is or
authorizes one charge on terms Reclack quoted; nothing here can move funds
on its own.

## Develop

```sh
./gradlew testDebugUnitTest
```

Tests run against MockWebServer on the JVM, so they need no device, no server
and no wallet. The client is plain Kotlin for that reason: only the
keystore-backed store touches the Android framework.

Built with AGP 9, which compiles Kotlin itself, so there is no
`kotlin-android` plugin here. `local.properties` needs `sdk.dir`.
