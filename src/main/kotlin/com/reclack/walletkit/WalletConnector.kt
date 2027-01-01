package com.reclack.walletkit

/** A connected wallet, as the connector sees it. */
data class WalletConnection(
    val address: String,
    /** The chain, as a CAIP-2 id: "eip155:8453", "solana:mainnet".
     *
     * A string rather than a number because not every chain has a numeric id.
     * Solana names its clusters, and a Long cannot hold one. */
    val chain: String,
    /** How the wallet named itself, for the person's recognition. Never used to
     * decide anything. */
    val connector: String,
    /** Which address shape this is. */
    val family: ChainFamily = ChainFamily.EVM,
) {
    /** The numeric chain id where there is one, else null. */
    val chainId: Long?
        get() = if (family == ChainFamily.EVM) {
            chain.substringAfterLast(':').toLongOrNull()
        } else {
            null
        }

    /** 0x1234…abcd. */
    val short: String
        get() = if (address.length > 10) {
            "${address.take(6)}…${address.takeLast(4)}"
        } else {
            address
        }
}

/** How the app introduces itself in a wallet's approval prompt. */
data class WalletAppIdentity(
    val name: String,
    val description: String,
    val url: String,
    val icons: List<String>,
    /** Where a wallet sends the person back to, as "reclack://". */
    val nativeScheme: String,
    val universalLink: String,
)

/**
 * A wallet this library can ask for a signature.
 *
 * An interface and no implementation, deliberately: an Android app brings its
 * own wallet SDK, and shipping one here would make this library an opinion
 * about which. Everything else in the kit talks to this.
 */
interface WalletConnector {
    /** The connected address, lowercased, or null when nothing is connected. */
    val address: String?

    /** The chain the wallet is on as a CAIP-2 id, or null when disconnected. */
    val chain: String?

    /** Which address shape this connector speaks. Defaulted to EVM, so a
     * connector written before Solana existed still conforms. */
    val family: ChainFamily
        get() = ChainFamily.EVM

    /** How the wallet named itself. */
    val name: String

    /** Opens the wallet picker and waits for a choice. */
    suspend fun connect(): WalletConnection

    /** Ends the wallet session. Does not end the Reclack session: signing out is
     * a separate call, because a disconnected wallet is still a proved one. */
    suspend fun disconnect()

    /** Asks the wallet to sign with personal_sign, returning 0x-prefixed hex. */
    suspend fun signPersonalMessage(message: String): String

    /** Asks the wallet to send a transaction, returning its hash.
     *
     * A hash is a submission, never a payment: what makes it a payment is
     * Reclack confirming the chain accepted it. Optional, because a
     * connector that only signs in never sends one. */
    suspend fun sendTransaction(to: String, data: String, value: String? = null): String =
        throw WalletKitException(
            WalletKitReason.UNAVAILABLE,
            "This connector cannot send a transaction.",
        )

    /** The receipt for a hash, or null while it is still unmined. */
    suspend fun receipt(hash: String): Map<String, String>? = null

    /** Reads the chain through a node, for a question with an answer.
     *
     * Optional: a connector that cannot read says so by throwing, and the
     * only thing that asks treats a throw as "this asset did not answer"
     * rather than as a failed connection. */
    suspend fun ethCall(to: String, data: String): String =
        throw WalletKitException(
            WalletKitReason.UNAVAILABLE,
            "This connector cannot read the chain.",
        )
}

/** Opens the picker and reports what happened, the way the browser
 * package's component does.
 *
 * The callbacks exist so a screen does not have to wrap this in its own
 * try/catch to tell a refusal from a failure: somebody closing the sheet is
 * [onCancel], and only a real fault is [onError]. */
suspend fun WalletConnector.open(
    request: ConnectRequest = ConnectRequest(),
    onConnect: ((ConnectResult) -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onError: ((String) -> Unit)? = null,
): ConnectResult? = try {
    val connection = connect()
    val result = ConnectResult(
        address = connection.address,
        chainId = connection.chainId ?: 0L,
        connector = connection.connector,
        // What connected, not what was asked for: a wallet that came back on
        // another family is a fact the screen has to show.
        family = connection.family,
        balances = balances(connection.address, request),
        chain = connection.chain,
    )
    onConnect?.invoke(result)
    result
} catch (e: WalletKitException) {
    // Dismissing the sheet is a choice, not a fault, and a screen that shows
    // an error for it is a screen that nags.
    if (e.reason == WalletKitReason.WALLET_REJECTED) {
        onCancel?.invoke()
    } else {
        onError?.invoke(e.message)
    }
    null
}

/** Reads what the wallet holds of each asset asked for.
 *
 * An asset the chain will not answer for is left out rather than reported as
 * zero: a connection must not fail because one token's node was unreachable,
 * and nor should it claim an empty wallet. */
private suspend fun WalletConnector.balances(
    owner: String,
    request: ConnectRequest,
): List<AssetBalance> {
    if (!request.wantsBalance) return emptyList()

    val out = mutableListOf<AssetBalance>()
    for (asset in request.assets.filter { it.family == ChainFamily.EVM }) {
        val bare = owner.removePrefix("0x").lowercase()
        // balanceOf(address), with the address right-aligned in a word.
        val data = "0x70a08231" + bare.padStart(64, '0')
        val raw = runCatching { ethCall(asset.token, data) }.getOrNull()
            ?: continue
        val hex = raw.removePrefix("0x")
        if (hex.isEmpty()) continue
        val amount = runCatching { java.math.BigInteger(hex, 16) }.getOrNull()
            ?: continue
        out.add(AssetBalance(asset, amount))
    }
    return out
}
