package com.reclack.walletkit.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a checkout sells, for a session this app creates itself.
 *
 * A server that has a secret key should create the session there instead and
 * hand the app the reference: it can set terms this cannot. */
@Serializable
data class CheckoutParams(
    /** The catalogue price this checkout sells. A recurring price makes
     * paying it start a subscription, since the price carries the cadence. */
    @SerialName("price_id") val priceId: String? = null,
    /** What to charge when no price is named, written the way it is read:
     * "100.00", not base units. A string, because money does not survive a
     * Double. A [priceId] wins over this. */
    val amount: String? = null,
    /** The networks the payer may choose between, the first leading. */
    val networks: List<String>? = null,
    /** Whatever you know about who is paying. Shown, never trusted as
     * identity: the wallet the chain records is what identifies a payer. */
    val customer: Map<String, String>? = null,
    /** Where the payer goes once they have paid.
     *
     * On a phone this is how a hosted checkout gets back to you: set it to
     * your own deep link and hand the incoming url to
     * [com.reclack.walletkit.checkout.LaunchedCheckout.complete]. */
    @SerialName("redirect_url") val redirectUrl: String? = null,
    /** Who bears the fees on this checkout. The merchant by default. */
    @SerialName("fee_payer") val feePayer: String? = null,
    /** How long the page stays payable, in seconds. Unguessable is not the
     * same as valid forever. */
    @SerialName("expires_in") val expiresIn: Int? = null,
)

/** A checkout that exists and can be paid. */
@Serializable
data class CheckoutSession(
    // The API calls the reference `id`; everything else here calls it a
    // reference, and one name is better than two for the same string.
    @SerialName("id") val reference: String,
    val url: String = "",
)

/** A merchant's payment session, as the payer sees it. */
@Serializable
data class Checkout(
    @SerialName("id") val reference: String,
    @SerialName("merchant_name") val merchantName: String = "",
    val amount: String = "0",
    /** The amount in the token's own units, which is what gets signed. */
    @SerialName("amount_atomic") val amountAtomic: String = "",
    val currency: String = "",
    val status: String = "",
    /** Which rail pays this: `transfer`, `subscription`, or `once` for the
     * relayed one-off that only the browser can sign today. */
    val rail: String = "transfer",
    /** How long the agreement runs, in seconds. Zero is no end. */
    @SerialName("term_seconds") val termSeconds: Long = 0,
    /** How often it charges, in seconds. */
    @SerialName("interval_seconds") val intervalSeconds: Long = 0,
    /** `fixed` or `metered`. */
    val mode: String = "fixed",
    /** How many charges an approval should cover, as billing decided. */
    @SerialName("approval_periods") val approvalPeriods: Int = 0,
    val networks: List<CheckoutNetwork> = emptyList(),
) {
    val isSubscription: Boolean get() = rail == "subscription"
}

/** One chain this checkout can be paid on, and the terms for it. */
@Serializable
data class CheckoutNetwork(
    val network: String = "",
    @SerialName("chain_id") val chainId: Long = 0,
    @SerialName("token_address") val tokenAddress: String = "",
    @SerialName("token_symbol") val tokenSymbol: String = "",
    @SerialName("token_decimals") val tokenDecimals: Int = 6,
    /** The subscription manager, where this network has one deployed. */
    @SerialName("contract_address") val contractAddress: String = "",
    /** Who gets paid. */
    val recipient: String = "",
    /** The amount in token units, where it differs per network. */
    @SerialName("amount_atomic") val amountAtomic: String = "",
    @SerialName("fee_bps") val feeBps: Long = 0,
    @SerialName("fee_recipient") val feeRecipient: String = "",
) {
    /** Whether this network carries what a payment needs. */
    val isPayable: Boolean
        get() = tokenAddress.isNotEmpty() && recipient.isNotEmpty()
}

/** What Reclack says about a transaction it has been handed.
 *
 * Usually pending: a submitted transaction is not a payment until the chain
 * has the confirmations the merchant requires. */
@Serializable
data class Confirmation(
    val status: String = "",
    val confirmations: Int = 0,
    val required: Int = 0,
    @SerialName("tx_hash") val txHash: String = "",
) {
    /** Whether the merchant has actually been paid. */
    val settled: Boolean get() = status == "active"
    val pending: Boolean get() = !settled
}
