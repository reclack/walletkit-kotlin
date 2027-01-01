package com.reclack.walletkit

import java.math.BigInteger

/** Which address shape a wallet uses.
 *
 * The same choice the browser package offers: restricting the picker to one
 * family where your checkout only settles on one. */
enum class ChainFamily(
    /** The CAIP-2 namespace this family connects under. */
    val namespace: String,
    /** What the engine calls it on the wire. Not the namespace: the engine
     * names the family, and CAIP names the chain. */
    val wire: String,
) {
    EVM("eip155", "evm"),
    SVM("solana", "svm"),
    ;

    companion object {
        /** Lenient on purpose: a family this build has not heard of reads as
         * EVM rather than failing a decode that would drop the whole row. */
        fun from(wire: String): ChainFamily =
            entries.firstOrNull { it.wire == wire } ?: EVM
    }
}

/** What a caller wants out of the connection. */
enum class ConnectIntent {
    /** The address, which every connection gives. */
    ADDRESS,

    /** The balance of an asset, read after connecting. */
    BALANCE,
}

/** A token to read a balance of.
 *
 * An intent of [ConnectIntent.BALANCE] needs something to be a balance of,
 * which is more than a flag can carry: a chain, a token and the decimals it
 * is written in. */
data class ConnectAsset(
    val chainId: Long,
    /** The token's contract address. */
    val token: String,
    /** How many decimals the token is written in. Kept beside the amount
     * rather than guessed from it: six and eighteen look the same in raw
     * units and differ by a factor of a trillion. */
    val decimals: Int,
    val family: ChainFamily = ChainFamily.EVM,
    val symbol: String = "",
)

/** What a connection is being asked for.
 *
 * The mobile counterpart of the browser package's `<reclack-connect>`
 * attributes, minus the ones that only mean something in a page: there is no
 * `variant`, because a wallet picker on a phone is always a sheet. */
data class ConnectRequest(
    /** Restricts the picker to one chain family. */
    val family: ChainFamily = ChainFamily.EVM,
    /** The chain the wallet must end up on. A wallet sitting on another one
     * is asked to switch before it signs; without this, none is forced. */
    val chainId: Long? = null,
    /** What the caller actually needs. A list because an address and a
     * balance are not alternatives.
     *
     * Address is always included whatever this says: a connection that does
     * not yield one is not a connection. */
    val intent: List<ConnectIntent> = listOf(ConnectIntent.ADDRESS),
    /** What to read a balance of, where [ConnectIntent.BALANCE] was asked
     * for. Asking for a balance with no asset reads nothing. */
    val assets: List<ConnectAsset> = emptyList(),
) {
    val wantsBalance: Boolean
        get() = ConnectIntent.BALANCE in intent && assets.isNotEmpty()
}

/** What a wallet holds of one token. */
data class AssetBalance(
    val asset: ConnectAsset,
    /** Raw token units. Divide by the asset's decimals to show it. */
    val amount: BigInteger,
)

/** A wallet that connected, and what was learned from it. */
data class ConnectResult(
    val address: String,
    /** The numeric chain id, or zero where the family has no such thing.
     * [chain] carries the CAIP-2 id either way. */
    val chainId: Long,
    /** How the wallet named itself, for the person's recognition. Never used
     * to decide anything. */
    val connector: String,
    val family: ChainFamily = ChainFamily.EVM,
    /** One entry per asset that answered. An asset the chain would not
     * answer for is absent rather than zero: not knowing and holding nothing
     * are different facts. */
    val balances: List<AssetBalance> = emptyList(),
    /** The chain as a CAIP-2 id: "eip155:8453", "solana:mainnet". */
    val chain: String = "",
)
