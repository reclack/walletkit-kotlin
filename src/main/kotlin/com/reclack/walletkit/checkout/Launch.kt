package com.reclack.walletkit.checkout

import android.net.Uri
import com.reclack.walletkit.WalletKitTheme
import kotlinx.coroutines.CompletableDeferred

/** Where the hosted checkout opens. */
enum class CheckoutLaunchMode {
    /** A Custom Tab over your app. The person stays in your app and comes
     * back to it. */
    IN_APP,

    /** The browser, as its own task. Use it where a wallet the payer relies
     * on lives there. */
    EXTERNAL,
}

/** How a launched checkout ended. */
enum class CheckoutStatus {
    /** Paid, as far as this device knows. Move somebody along with it; never
     * release what they bought. Fulfil on the webhook. */
    PAID,

    /** They closed it, or came back without paying. */
    CANCELLED,

    /** The checkout reported a failure. */
    FAILED,
}

/** What came back from a launched checkout. */
data class CheckoutOutcome(
    val status: CheckoutStatus,
    val reference: String? = null,
    /** The transaction hash, where the return url carried one. */
    val transaction: String? = null,
    /** What went wrong, for [CheckoutStatus.FAILED]. */
    val message: String? = null,
) {
    val isPaid: Boolean get() = status == CheckoutStatus.PAID
}

/** What a caller can say about a checkout it opens. */
data class LaunchOptions(
    val mode: CheckoutLaunchMode = CheckoutLaunchMode.IN_APP,
    /** How the page should look. Merchant branding wins over it. */
    val theme: WalletKitTheme? = null,
    /** The page is open. */
    val onReady: ((String) -> Unit)? = null,
    /** The payment went through, as far as this device knows.
     *
     * Use it to move somebody along, never to release what they bought: it
     * reports what one device believes, and a device is not where money
     * settles. Fulfil on the webhook. */
    val onSuccess: ((CheckoutOutcome) -> Unit)? = null,
    val onError: ((String) -> Unit)? = null,
    /** They closed it, or came back without paying. */
    val onClose: (() -> Unit)? = null,
)

/** A checkout that is open, and the way it finishes.
 *
 * A phone has no iframe to listen to, so completion arrives the way the web
 * handles a redirect: the hosted page sends the payer to the checkout's
 * `redirect_url`. Point that at your own deep link and hand the url you
 * receive to [complete]. */
class LaunchedCheckout internal constructor(
    val reference: String,
    val url: String,
    private val options: LaunchOptions,
) {
    private val done = CompletableDeferred<CheckoutOutcome>()

    val isDone: Boolean get() = done.isCompleted

    /** Waits for the checkout to finish, one way or another. */
    suspend fun result(): CheckoutOutcome = done.await()

    /** Reads the deep link the hosted page came back to.
     *
     * Anything the url does not say is read as cancelled rather than paid: a
     * return somebody triggered by closing the tab must never look like money
     * arriving. */
    fun complete(uri: Uri) {
        val reference = uri.getQueryParameter("reference") ?: this.reference
        val transaction = uri.getQueryParameter("transaction")
            ?: uri.getQueryParameter("tx")

        when (uri.getQueryParameter("status")?.lowercase()) {
            "paid", "succeeded", "success" -> finish(
                CheckoutOutcome(CheckoutStatus.PAID, reference, transaction)
            )
            "failed", "error" -> finish(
                CheckoutOutcome(
                    status = CheckoutStatus.FAILED,
                    reference = reference,
                    message = uri.getQueryParameter("message")
                        ?: "The payment failed.",
                )
            )
            else -> finish(
                CheckoutOutcome(CheckoutStatus.CANCELLED, reference)
            )
        }
    }

    /** Gives up on this checkout, for a caller whose tab was dismissed. */
    fun close() = finish(CheckoutOutcome(CheckoutStatus.CANCELLED, reference))

    /** Settles the result and fires the callback that matches it. Safe to
     * call twice: a payer who pays and then closes the tab has still paid. */
    internal fun finish(outcome: CheckoutOutcome) {
        if (!done.complete(outcome)) return

        when (outcome.status) {
            CheckoutStatus.PAID -> options.onSuccess?.invoke(outcome)
            CheckoutStatus.FAILED ->
                options.onError?.invoke(outcome.message ?: "The payment failed.")
            CheckoutStatus.CANCELLED -> options.onClose?.invoke()
        }
    }
}
